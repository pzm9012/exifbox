package com.fmyron.exifbox

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowInsetsControllerCompat
import com.fmyron.exifbox.app.ExifEditorApp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoPickerDefaults
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.picker.AndroidMediaStoreGallerySource
import com.fmyron.exifbox.picker.AndroidReadPermissionHost
import com.fmyron.exifbox.platform.AndroidExifRepository
import com.fmyron.exifbox.platform.AndroidWritePermissionHost
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.AppearanceDefaults
import com.fmyron.exifbox.ui.settings.AppearanceOptions
import com.fmyron.exifbox.ui.settings.PhotoPickerOptions
import com.fmyron.exifbox.ui.settings.ThemeMode
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity(), AndroidWritePermissionHost, AndroidReadPermissionHost, PlatformPhotoPicker {

    private var pendingWriteDeferred: CompletableDeferred<Boolean>? = null
    private var pendingLegacyWriteDeferred: CompletableDeferred<Boolean>? = null
    private var pendingReadPermissionDeferred: CompletableDeferred<Boolean>? = null
    private var pendingSystemPickDeferred: CompletableDeferred<List<Uri>>? = null
    private var shareEventCounter = 0L
    private val sharedImportState = mutableStateOf<SharedImportEvent?>(null)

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
        pendingSystemPickDeferred?.complete(uris)
        pendingSystemPickDeferred = null
    }

    // 系统文件选择器，也作为系统照片选择器不可用时的兜底。
    private val documentsPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        pendingSystemPickDeferred?.complete(uris)
        pendingSystemPickDeferred = null
    }

    private var lastAppearanceConfig = AppearanceConfig()

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialAppearance = loadAppearanceConfig()
        lastAppearanceConfig = initialAppearance
        updateEdgeToEdge(initialAppearance)
        super.onCreate(savedInstanceState)

        handleShareIntent(intent)

        val repository = AndroidExifRepository(
            context = applicationContext,
            permissionHost = this,
        )
        val gallerySource = AndroidMediaStoreGallerySource(
            context = applicationContext,
            permissionHost = this,
        )
        val pickerModeState = mutableStateOf(loadPickerMode())
        val appearanceState = mutableStateOf(initialAppearance)

        setContent {
            ExifEditorApp(
                repository = repository,
                photoPicker = this@MainActivity,
                gallerySource = gallerySource,
                sharedImportEvent = sharedImportState.value,
                photoPickerOptions = PhotoPickerOptions(
                    mode = pickerModeState.value,
                    onModeChange = { mode ->
                        pickerModeState.value = mode
                        savePickerMode(mode)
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
                appVersion = BuildConfig.VERSION_NAME,
            )
        }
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
        super.onDestroy()
    }

    override suspend fun launchIntentSenderForResult(pendingIntent: PendingIntent): Boolean {
        if (pendingWriteDeferred != null) return false
        val deferred = CompletableDeferred<Boolean>()
        pendingWriteDeferred = deferred
        val launched = runCatching {
            writeRequestLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
        }.isSuccess
        if (!launched) {
            if (pendingWriteDeferred === deferred) pendingWriteDeferred = null
            return false
        }
        return try {
            deferred.await()
        } finally {
            if (pendingWriteDeferred === deferred) pendingWriteDeferred = null
        }
    }

    override suspend fun requestLegacyWriteStoragePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        if (pendingLegacyWriteDeferred != null) return false
        val deferred = CompletableDeferred<Boolean>()
        pendingLegacyWriteDeferred = deferred
        val launched = runCatching {
            legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.isSuccess
        if (!launched) {
            if (pendingLegacyWriteDeferred === deferred) pendingLegacyWriteDeferred = null
            return false
        }
        return try {
            deferred.await()
        } finally {
            if (pendingLegacyWriteDeferred === deferred) pendingLegacyWriteDeferred = null
        }
    }

    override suspend fun requestReadMediaPermissions(permissions: Array<String>): Boolean {
        if (pendingReadPermissionDeferred != null) return false
        val deferred = CompletableDeferred<Boolean>()
        pendingReadPermissionDeferred = deferred
        val launched = runCatching {
            readPermissionsLauncher.launch(permissions)
        }.isSuccess
        if (!launched) {
            if (pendingReadPermissionDeferred === deferred) pendingReadPermissionDeferred = null
            return false
        }
        return try {
            deferred.await()
        } finally {
            if (pendingReadPermissionDeferred === deferred) pendingReadPermissionDeferred = null
        }
    }

    override suspend fun pickPhotos(): List<PhotoAssetRef> {
        if (pendingSystemPickDeferred != null) return emptyList()
        val deferred = CompletableDeferred<List<Uri>>()
        pendingSystemPickDeferred = deferred
        val launched = runCatching {
            systemPhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }.isSuccess
        if (!launched) {
            val fallbackLaunched = runCatching {
                documentsPickerLauncher.launch(arrayOf("image/*"))
            }.isSuccess
            if (!fallbackLaunched) {
                if (pendingSystemPickDeferred === deferred) pendingSystemPickDeferred = null
                return emptyList()
            }
        }
        return try {
            deferred.await().map { uriToAssetRef(it) }
        } finally {
            if (pendingSystemPickDeferred === deferred) pendingSystemPickDeferred = null
        }
    }

    override suspend fun pickDocuments(): List<PhotoAssetRef> {
        if (pendingSystemPickDeferred != null) return emptyList()
        val deferred = CompletableDeferred<List<Uri>>()
        pendingSystemPickDeferred = deferred
        val launched = runCatching {
            documentsPickerLauncher.launch(arrayOf("image/*"))
        }.isSuccess
        if (!launched) {
            if (pendingSystemPickDeferred === deferred) pendingSystemPickDeferred = null
            return emptyList()
        }
        return try {
            deferred.await().map { uriToAssetRef(it) }
        } finally {
            if (pendingSystemPickDeferred === deferred) pendingSystemPickDeferred = null
        }
    }

    override fun openWithOtherApp(asset: PhotoAssetRef) {
        val uri = Uri.parse(asset.uriOrPath)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, asset.mimeType.ifBlank { "image/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(viewIntent, "用其他应用打开"))
        }
    }

    private fun loadPickerMode(): PhotoPickerMode {
        return PhotoPickerDefaults.decode(
            stored = settingsPrefs.getString(KEY_PICKER_MODE, null),
            systemPickerSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        )
    }

    private fun savePickerMode(mode: PhotoPickerMode) {
        settingsPrefs.edit()
            .putString(KEY_PICKER_MODE, PhotoPickerDefaults.encode(mode))
            .apply()
    }

    private fun loadAppearanceConfig(): AppearanceConfig {
        return AppearanceConfig(
            style = AppearanceDefaults.decodeStyle(settingsPrefs.getString(KEY_THEME_STYLE, null)),
            mode = AppearanceDefaults.decodeMode(settingsPrefs.getString(KEY_THEME_MODE, null)),
            enableBlur = settingsPrefs.getBoolean(KEY_ENABLE_BLUR, true),
            enablePredictiveBack = settingsPrefs.getBoolean(KEY_ENABLE_PREDICTIVE_BACK, true),
        )
    }

    private fun saveAppearanceConfig(config: AppearanceConfig) {
        settingsPrefs.edit()
            .putString(KEY_THEME_STYLE, AppearanceDefaults.encodeStyle(config.style))
            .putString(KEY_THEME_MODE, AppearanceDefaults.encodeMode(config.mode))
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
            shareEventCounter += 1L
            sharedImportState.value = SharedImportEvent(
                eventId = shareEventCounter,
                assets = uris.map { uriToAssetRef(it) },
            )
        }
    }

    private fun uriToAssetRef(uri: Uri): PhotoAssetRef {
        val mimeType = contentResolver.getType(uri) ?: "image/jpeg"
        val fileName = queryDisplayName(uri) ?: fallbackFileName(mimeType)
        val canWrite = AndroidExifRepository.isWritableMediaStoreUri(uri) &&
            AndroidExifRepository.isInPlaceWritableFormat(mimeType, fileName)
        return PhotoAssetRef(
            id = uri.toString(),
            uriOrPath = uri.toString(),
            fileName = fileName,
            mimeType = mimeType,
            canModifyOriginal = canWrite,
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        val candidates = buildList {
            // Picker URI 可转换为底层 MediaStore URI，后者能拿到真实文件名。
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
            // Photo Picker 的 OpenableColumns 可能返回数字 ID，优先查 PickerMediaColumns。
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
        val baseName = value.substringBeforeLast('.', value)
        return baseName.isNotEmpty() && baseName.length <= 12 && baseName.all { it.isDigit() }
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
        return "照片.$extension"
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
        const val KEY_THEME_STYLE = "theme_style"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ENABLE_BLUR = "enable_blur"
        const val KEY_ENABLE_PREDICTIVE_BACK = "enable_predictive_back"
    }
}
