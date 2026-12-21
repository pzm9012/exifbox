package com.fmyron.exifbox

import com.fmyron.exifbox.i18n.appStrings
import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowInsetsControllerCompat
import com.fmyron.exifbox.app.ExifEditorApp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoPickerDefaults
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.SaveModePreferenceDefaults
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.picker.AndroidMediaStoreGallerySource
import com.fmyron.exifbox.picker.AndroidReadPermissionHost
import com.fmyron.exifbox.platform.AndroidBackgroundTaskGuard
import com.fmyron.exifbox.platform.AndroidExifRepository
import com.fmyron.exifbox.platform.AndroidHistoryStore
import com.fmyron.exifbox.platform.AndroidWritePermissionHost
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.AppearanceDefaults
import com.fmyron.exifbox.ui.settings.AppearanceOptions
import com.fmyron.exifbox.ui.settings.MediaManagementOptions
import com.fmyron.exifbox.ui.settings.PhotoPickerOptions
import com.fmyron.exifbox.ui.settings.SaveModePreferenceOptions
import com.fmyron.exifbox.ui.settings.ThemeMode
import com.fmyron.exifbox.ui.theme.appearanceLaunchBackgroundArgb
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity(), AndroidWritePermissionHost, AndroidReadPermissionHost, PlatformPhotoPicker {

    @Volatile private var pendingWriteDeferred: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingLegacyWriteDeferred: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingReadPermissionDeferred: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingSystemPickDeferred: CompletableDeferred<List<Uri>>? = null
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var shareEventCounter = 0L

    /** 已投递给 UI 的最大分享事件序号；用于丢弃并发时乱序到达的旧事件。 */
    private var deliveredShareEventId = 0L
    private var hasPromptedDocumentLocationPermission = false
    private val sharedImportState = mutableStateOf<SharedImportEvent?>(null)
    private val canManageMediaState = mutableStateOf(false)

    private val settingsPrefs by lazy { getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE) }

    private val writeRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        pendingWriteDeferred?.complete(result.resultCode == Activity.RESULT_OK)
        pendingWriteDeferred = null
    }

    private val legacyWritePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        pendingLegacyWriteDeferred?.complete(granted)
        pendingLegacyWriteDeferred = null
    }

    private val readPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val primaryReadGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            grants[Manifest.permission.READ_MEDIA_IMAGES] == true ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    grants[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true)
        } else {
            grants[Manifest.permission.READ_EXTERNAL_STORAGE] == true
        }
        pendingReadPermissionDeferred?.complete(primaryReadGranted)
        pendingReadPermissionDeferred = null
    }

    private val systemPhotoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        val pending = pendingSystemPickDeferred
        pendingSystemPickDeferred = null
        pending?.complete(uris)
    }

    // 系统文件选择器（附带 SHOW_ADVANCED 以显示内部存储目录，便于直读未脱敏原图），也作为系统照片选择器不可用时的兜底。
    private val documentsPickerLauncher = registerForActivityResult(
        object : ActivityResultContracts.OpenMultipleDocuments() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    putExtra("android.content.extra.SHOW_ADVANCED", true)
                    putExtra("android.content.extra.FANCY", true)
                    // 申请可持久化授权：否则进程重启后，历史里这些 SAF 文档的撤销会因权限失效而失败
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
            }
        },
    ) { uris ->
        persistSafPermissions(uris)
        val pending = pendingSystemPickDeferred
        pendingSystemPickDeferred = null
        pending?.complete(uris)
    }

    private var lastAppearanceConfig = AppearanceConfig()

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialAppearance = loadAppearanceConfig()
        lastAppearanceConfig = initialAppearance
        updateEdgeToEdge(initialAppearance)
        super.onCreate(savedInstanceState)

        canManageMediaState.value = AndroidExifRepository.canManageMedia(this)
        handleShareIntent(intent)

        val repository = AndroidExifRepository(
            context = applicationContext,
            permissionHost = this,
        )
        val gallerySource = AndroidMediaStoreGallerySource(
            context = applicationContext,
            permissionHost = this,
        )
        val historyStore = AndroidHistoryStore(context = applicationContext)
        val backgroundTaskGuard = AndroidBackgroundTaskGuard(context = applicationContext)
        val pickerModeState = mutableStateOf(loadPickerMode())
        val saveModePreferenceState = mutableStateOf(loadSaveModePreference())
        val appearanceState = mutableStateOf(initialAppearance)
        val showWelcomeState = mutableStateOf(!loadWelcomeShown())

        setContent {
            ExifEditorApp(
                repository = repository,
                photoPicker = this@MainActivity,
                gallerySource = gallerySource,
                historyStore = historyStore,
                backgroundTaskGuard = backgroundTaskGuard,
                sharedImportEvent = sharedImportState.value,
                onSharedImportHandled = { assets ->
                    // 只清空「刚处理完的这一批」：加载期间可能已有更新的分享事件写进同一个状态槽，
                    // 无条件清空会把新事件一起吞掉
                    val current = sharedImportState.value
                    if (current != null && current.assets === assets) {
                        sharedImportState.value = null
                    }
                },
                photoPickerOptions = PhotoPickerOptions(
                    mode = pickerModeState.value,
                    onModeChange = { mode ->
                        pickerModeState.value = mode
                        savePickerMode(mode)
                    },
                ),
                mediaManagementOptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaManagementOptions(
                        isGranted = canManageMediaState.value,
                        onOpenSettings = ::openManageMediaSettings,
                    )
                } else {
                    null
                },
                saveModePreferenceOptions = SaveModePreferenceOptions(
                    preference = saveModePreferenceState.value,
                    onPreferenceChange = { pref ->
                        saveModePreferenceState.value = pref
                        saveSaveModePreference(pref)
                    },
                ),
                appearanceOptions = AppearanceOptions(
                    config = appearanceState.value,
                    onConfigChange = { next ->
                        appearanceState.value = next
                        lastAppearanceConfig = next
                        saveAppearanceConfig(next)
                        updateEdgeToEdge(next)
                    },
                ),
                onShowToast = ::showToast,
                showWelcomeDialog = showWelcomeState.value,
                onDismissWelcomeDialog = {
                    showWelcomeState.value = false
                    saveWelcomeShown()
                },
                appVersion = BuildConfig.VERSION_NAME,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        canManageMediaState.value = AndroidExifRepository.canManageMedia(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateEdgeToEdge(lastAppearanceConfig)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    override fun onDestroy() {
        pendingWriteDeferred?.complete(false)
        pendingWriteDeferred = null
        pendingLegacyWriteDeferred?.complete(false)
        pendingLegacyWriteDeferred = null
        pendingReadPermissionDeferred?.complete(false)
        pendingReadPermissionDeferred = null
        pendingSystemPickDeferred?.complete(emptyList())
        pendingSystemPickDeferred = null
        activityScope.cancel()
        super.onDestroy()
    }

    override suspend fun launchIntentSenderForResult(pendingIntent: PendingIntent): Boolean =
        withContext(Dispatchers.Main.immediate) {
            if (pendingWriteDeferred != null) return@withContext false
            val deferred = CompletableDeferred<Boolean>()
            pendingWriteDeferred = deferred
            val launched = runCatching {
                writeRequestLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            }.isSuccess
            if (!launched) {
                if (pendingWriteDeferred === deferred) pendingWriteDeferred = null
                return@withContext false
            }
            try {
                deferred.await()
            } finally {
                if (pendingWriteDeferred === deferred) pendingWriteDeferred = null
            }
        }

    override suspend fun requestLegacyWriteStoragePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        return withContext(Dispatchers.Main.immediate) {
            if (pendingLegacyWriteDeferred != null) return@withContext false
            val deferred = CompletableDeferred<Boolean>()
            pendingLegacyWriteDeferred = deferred
            val launched = runCatching {
                legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }.isSuccess
            if (!launched) {
                if (pendingLegacyWriteDeferred === deferred) pendingLegacyWriteDeferred = null
                return@withContext false
            }
            try {
                deferred.await()
            } finally {
                if (pendingLegacyWriteDeferred === deferred) pendingLegacyWriteDeferred = null
            }
        }
    }

    override suspend fun requestReadMediaPermissions(permissions: Array<String>): Boolean =
        withContext(Dispatchers.Main.immediate) {
            if (pendingReadPermissionDeferred != null) return@withContext false
            val deferred = CompletableDeferred<Boolean>()
            pendingReadPermissionDeferred = deferred
            val launched = runCatching {
                readPermissionsLauncher.launch(permissions)
            }.isSuccess
            if (!launched) {
                if (pendingReadPermissionDeferred === deferred) pendingReadPermissionDeferred = null
                return@withContext false
            }
            try {
                deferred.await()
            } finally {
                if (pendingReadPermissionDeferred === deferred) pendingReadPermissionDeferred = null
            }
        }

    private suspend fun awaitSystemPicker(launchPicker: () -> Boolean): List<Uri> =
        withContext(Dispatchers.Main.immediate) {
            if (pendingSystemPickDeferred != null) return@withContext emptyList()
            val deferred = CompletableDeferred<List<Uri>>()
            pendingSystemPickDeferred = deferred
            if (!launchPicker()) {
                if (pendingSystemPickDeferred === deferred) pendingSystemPickDeferred = null
                return@withContext emptyList()
            }
            // Keep an in-flight request reserved until its ActivityResult callback (or onDestroy).
            // Caller cancellation must not let an old result complete a subsequent request.
            deferred.await()
        }

    override suspend fun pickPhotos(): List<PhotoAssetRef> {
        val uris = awaitSystemPicker {
            runCatching {
                systemPhotoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }.isSuccess || runCatching {
                documentsPickerLauncher.launch(arrayOf("image/*"))
            }.isSuccess
        }
        return withContext(Dispatchers.IO) { uris.mapNotNull { uriToAssetRefSafely(it) } }
    }

    override suspend fun pickDocuments(): List<PhotoAssetRef> {
        val uris = awaitSystemPicker {
            runCatching {
                documentsPickerLauncher.launch(arrayOf("image/*"))
            }.isSuccess
        }
        ensureMediaLocationPermissionForDocuments(uris)
        return withContext(Dispatchers.IO) { uris.mapNotNull { uriToAssetRefSafely(it) } }
    }

    /**
     * 系统文件选择器从「最近/图片」选中照片时返回 media.documents URI，Android 10+ 会剥离 GPS，
     * 需获得 ACCESS_MEDIA_LOCATION（及对应相册读取权限）后通过 MediaStore.setRequireOriginal 读取原图位置。
     */
    private suspend fun ensureMediaLocationPermissionForDocuments(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uris.isEmpty()) return
        val hasMediaLocation = checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasMediaLocation || hasPromptedDocumentLocationPermission) return
        val needsMediaStoreRead = uris.any { uri ->
            AndroidExifRepository.resolveDocumentMediaStoreUri(this, uri) != null
        }
        if (!needsMediaStoreRead) return

        hasPromptedDocumentLocationPermission = true
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            add(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }.toTypedArray()
        requestReadMediaPermissions(permissions)
    }

    private fun showToast(message: String) {
        runOnUiThread {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openManageMediaSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val manageIntent = Intent(
            Settings.ACTION_REQUEST_MANAGE_MEDIA,
            Uri.parse("package:$packageName"),
        )
        val launched = runCatching { startActivity(manageIntent) }.isSuccess
        if (!launched) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName"),
                    ),
                )
            } catch (_: Throwable) {
            }
        }
    }

    override val supportsOpenWithOtherApp: Boolean = true

    override fun openWithOtherApp(asset: PhotoAssetRef) {
        val uri = Uri.parse(asset.uriOrPath)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, asset.mimeType.ifBlank { "image/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(viewIntent, appStrings().menuOpenWithOtherApp))
        } catch (_: Throwable) {
            showToast(appStrings().noImageViewerAvailable)
        }
    }

    private fun loadPickerMode(): PhotoPickerMode {
        return PhotoPickerDefaults.decode(
            stored = settingsPrefs.getString(KEY_PICKER_MODE, null),
        )
    }

    private fun savePickerMode(mode: PhotoPickerMode) {
        settingsPrefs.edit()
            .putString(KEY_PICKER_MODE, PhotoPickerDefaults.encode(mode))
            .apply()
    }

    private fun loadWelcomeShown(): Boolean {
        return settingsPrefs.getBoolean(KEY_WELCOME_SHOWN, false)
    }

    private fun saveWelcomeShown() {
        settingsPrefs.edit()
            .putBoolean(KEY_WELCOME_SHOWN, true)
            .apply()
    }

    private fun loadSaveModePreference(): SaveModePreference {
        return SaveModePreferenceDefaults.decode(
            stored = settingsPrefs.getString(KEY_SAVE_MODE_PREFERENCE, null),
        )
    }

    private fun saveSaveModePreference(preference: SaveModePreference) {
        settingsPrefs.edit()
            .putString(KEY_SAVE_MODE_PREFERENCE, SaveModePreferenceDefaults.encode(preference))
            .apply()
    }

    private fun loadAppearanceConfig(): AppearanceConfig {
        val rawStyle = settingsPrefs.getString(KEY_THEME_STYLE, null)
        val enableMonet = if (settingsPrefs.contains(KEY_ENABLE_MONET)) {
            settingsPrefs.getBoolean(KEY_ENABLE_MONET, false)
        } else {
            AppearanceDefaults.legacyMonetEnabled(rawStyle)
        }
        val dynamicColor = if (settingsPrefs.contains(KEY_DYNAMIC_COLOR)) {
            settingsPrefs.getBoolean(KEY_DYNAMIC_COLOR, true)
        } else {
            AppearanceDefaults.legacyDynamicColor(rawStyle)
        }
        return AppearanceConfig(
            style = AppearanceDefaults.decodeStyle(rawStyle),
            mode = AppearanceDefaults.decodeMode(settingsPrefs.getString(KEY_THEME_MODE, null)),
            enableMonet = enableMonet,
            dynamicColor = dynamicColor,
            paletteStyle = AppearanceDefaults.decodePaletteStyle(settingsPrefs.getString(KEY_PALETTE_STYLE, null)),
            colorSpec = AppearanceDefaults.decodeColorSpec(settingsPrefs.getString(KEY_COLOR_SPEC, null)),
            enableBlur = settingsPrefs.getBoolean(KEY_ENABLE_BLUR, true),
            enablePredictiveBack = settingsPrefs.getBoolean(KEY_ENABLE_PREDICTIVE_BACK, true),
        )
    }

    private fun saveAppearanceConfig(config: AppearanceConfig) {
        settingsPrefs.edit()
            .putString(KEY_THEME_STYLE, AppearanceDefaults.encodeStyle(config.style))
            .putString(KEY_THEME_MODE, AppearanceDefaults.encodeMode(config.mode))
            .putBoolean(KEY_ENABLE_MONET, config.enableMonet)
            .putBoolean(KEY_DYNAMIC_COLOR, config.dynamicColor)
            .putString(KEY_PALETTE_STYLE, AppearanceDefaults.encodePaletteStyle(config.paletteStyle))
            .putString(KEY_COLOR_SPEC, AppearanceDefaults.encodeColorSpec(config.colorSpec))
            .putBoolean(KEY_ENABLE_BLUR, config.enableBlur)
            .putBoolean(KEY_ENABLE_PREDICTIVE_BACK, config.enablePredictiveBack)
            .apply()
    }

    private fun updateEdgeToEdge(config: AppearanceConfig) {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val isDark = when (config.mode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }
        val barStyle = when (config.mode) {
            ThemeMode.LIGHT -> SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            ThemeMode.DARK -> SystemBarStyle.dark(Color.TRANSPARENT)
            ThemeMode.SYSTEM -> SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            ) { res ->
                (res.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        // 启动窗口背景跟随「用户强制主题」而不是系统夜间模式：
        // themes.xml 的 windowBackground 只有 values / values-night 两套，强制浅色/深色时首帧会闪一下。
        // 颜色统一由 appearanceLaunchBackgroundArgb 给出（Miuix 白/#242424、COUI 灰/#000000、Material surfaceContainer），
        // 新增引擎只需要改那一处，避免这里再漏一个分支。
        val launchBackground = appearanceLaunchBackgroundArgb(config, systemDark)
        window.setBackgroundDrawable(ColorDrawable(launchBackground))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        // 同一次分享只消费一次：配置变更重建 Activity 时系统会复用同一个 Intent 实例，
        // 打上标记后不再重复导入（否则退出编辑、切主题后会被重新拉回编辑页）。
        // 进程被杀后系统从 ActivityRecord 重建 Intent 不带此标记，冷启动恢复导入不受影响。
        if (intent.getBooleanExtra(KEY_SHARE_INTENT_CONSUMED, false)) return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = getParcelableUri(intent, Intent.EXTRA_STREAM)
                val clipUri = intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                listOfNotNull(streamUri ?: clipUri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val extraUris = getParcelableUriList(intent, Intent.EXTRA_STREAM)
                if (extraUris.isNotEmpty()) {
                    extraUris
                } else {
                    val clip = intent.clipData
                    buildList {
                        if (clip != null) {
                            for (i in 0 until clip.itemCount) {
                                clip.getItemAt(i)?.uri?.let { add(it) }
                            }
                        }
                    }
                }
            }
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            intent.putExtra(KEY_SHARE_INTENT_CONSUMED, true)
            val eventId = ++shareEventCounter
            activityScope.launch {
                // 逐个 URI 隔离异常：单个坏 URI 不能让整批分享失败（更不能把异常抛进主线程）
                val assets = withContext(Dispatchers.IO) { uris.mapNotNull { uriToAssetRefSafely(it) } }
                // 并发分享按序号丢弃过期事件：后开始的协程可能先完成，旧事件不能覆盖新事件
                if (eventId <= deliveredShareEventId) return@launch
                if (assets.isEmpty()) {
                    showToast(appStrings().shareImportFailedToast)
                    return@launch
                }
                deliveredShareEventId = eventId
                sharedImportState.value = SharedImportEvent(
                    eventId = eventId,
                    assets = assets,
                )
            }
        }
    }

    /** [uriToAssetRef] 的隔离版：单个 URI 读取失败（SecurityException/Provider 异常）只丢这一张。 */
    /**
     * 把系统文件选择器的授权持久化下来（重启后历史撤销仍能直接读写）。
     * 拿不到时明确提示「仅本次会话可撤销」，而不是等到撤销时才报权限错误。
     */
    private fun persistSafPermissions(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        var allPersisted = true
        uris.forEach { uri ->
            val persisted = runCatching {
                contentResolver.takePersistableUriPermission(uri, readWrite)
            }.isSuccess || runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!persisted) allPersisted = false
        }
        if (!allPersisted) {
            showToast(appStrings().safPermissionNotPersistedToast)
        }
    }

    private fun uriToAssetRefSafely(uri: Uri): PhotoAssetRef? =
        runCatching { uriToAssetRef(uri) }.getOrNull()

    private fun uriToAssetRef(uri: Uri): PhotoAssetRef {
        // 仅当还原后的 MediaStore URI 本身可读时直接替换；否则保留原 SAF URI 供读取预览，
        // 写入阶段再由 AndroidExifRepository 还原并走 MediaStore.createWriteRequest 授权。
        val resolvedMediaUri = AndroidExifRepository.resolveDocumentMediaStoreUri(this, uri)
        val effectiveUri = if (resolvedMediaUri != null && isReadableUri(resolvedMediaUri)) {
            resolvedMediaUri
        } else {
            uri
        }
        val mimeType = contentResolver.getType(effectiveUri)
            ?: contentResolver.getType(uri)
            ?: "image/jpeg"
        val fileName = queryDisplayName(effectiveUri)
            ?: queryDisplayName(uri)
            ?: fallbackFileName(mimeType)
        val canWrite = AndroidExifRepository.canAttemptInPlaceWrite(this, effectiveUri) &&
            AndroidExifRepository.isInPlaceWritableFormat(mimeType, fileName)
        val displayPath = queryDisplayPath(effectiveUri, uri, fileName)
        return PhotoAssetRef(
            id = effectiveUri.toString(),
            uriOrPath = effectiveUri.toString(),
            fileName = fileName,
            mimeType = mimeType,
            canModifyOriginal = canWrite,
            displayPath = displayPath,
        )
    }

    private fun queryDisplayPath(effectiveUri: Uri, originalUri: Uri, fileName: String): String? {
        val candidates = listOf(effectiveUri, originalUri).distinct()
        val projection = buildList {
            @Suppress("DEPRECATION")
            add(MediaStore.Images.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()
        for (candidate in candidates) {
            val resolved = runCatching {
                contentResolver.query(candidate, projection, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    @Suppress("DEPRECATION")
                    val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx)?.takeIf { it.isNotBlank() } else null
                    if (dataPath != null) return@use dataPath
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val relIdx = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                        val relPath = if (relIdx >= 0) cursor.getString(relIdx)?.takeIf { it.isNotBlank() } else null
                        if (relPath != null) return@use "${relPath.trimEnd('/')}/$fileName"
                    }
                    null
                }
            }.getOrNull()
            if (!resolved.isNullOrBlank()) return resolved
        }
        if (DocumentsContract.isDocumentUri(this, originalUri)) {
            val docId = runCatching { DocumentsContract.getDocumentId(originalUri) }.getOrNull()
            if (!docId.isNullOrBlank()) {
                return when {
                    docId.startsWith("primary:") -> "/storage/emulated/0/${docId.removePrefix("primary:")}"
                    docId.startsWith("raw:") -> docId.removePrefix("raw:")
                    docId.contains(':') -> docId.substringAfter(':')
                    else -> docId
                }
            }
        }
        return originalUri.path?.takeIf { it.startsWith("/") }
    }

    private fun isReadableUri(uri: Uri): Boolean {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { true } ?: false
        }.getOrDefault(false)
    }

    private fun queryDisplayName(uri: Uri): String? {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                uri.pathSegments.firstOrNull() == "picker"
            ) {
                runCatching { MediaStore.getMediaUri(this@MainActivity, uri) }
                    .getOrNull()
                    ?.let { add(it) }
            }
            add(uri)
        }
        val columns = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(MediaStore.PickerMediaColumns.DISPLAY_NAME)
                add(MediaStore.PickerMediaColumns.DATA)
            }
            add(OpenableColumns.DISPLAY_NAME)
        }.distinct()

        for (candidate in candidates) {
            for (column in columns) {
                val value = queryColumn(candidate, column) ?: continue
                val name = value.substringAfterLast('/').substringAfterLast('\\')
                if (name.isNotBlank() && !looksLikeNumericId(name)) {
                    return name
                }
            }
        }
        return null
    }

    private fun queryColumn(uri: Uri, column: String): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun looksLikeNumericId(value: String): Boolean {
        if (value.contains('.')) return false
        return value.isNotEmpty() && value.length <= 12 && value.all { it.isDigit() }
    }

    private fun fallbackFileName(mimeType: String): String {
        val extension = when {
            mimeType.contains("png", ignoreCase = true) -> "png"
            mimeType.contains("webp", ignoreCase = true) -> "webp"
            mimeType.contains("heic", ignoreCase = true) -> "heic"
            mimeType.contains("heif", ignoreCase = true) -> "heif"
            mimeType.contains("gif", ignoreCase = true) -> "gif"
            else -> "jpg"
        }
        return "${appStrings().fallbackPhotoNamePrefix}.$extension"
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent, key: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUriList(intent: Intent, key: String): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
        }
    }

    private companion object {
        const val SETTINGS_PREFS = "exif_settings"
        const val KEY_PICKER_MODE = "photo_picker_mode"
        const val KEY_SAVE_MODE_PREFERENCE = "save_mode_preference"
        const val KEY_THEME_STYLE = "theme_style"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ENABLE_MONET = "enable_monet"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_PALETTE_STYLE = "palette_style"
        const val KEY_COLOR_SPEC = "color_spec"
        const val KEY_ENABLE_BLUR = "enable_blur"
        const val KEY_ENABLE_PREDICTIVE_BACK = "enable_predictive_back"
        const val KEY_WELCOME_SHOWN = "welcome_dialog_shown"
        const val KEY_SHARE_INTENT_CONSUMED = "share_intent_consumed"
    }
}
