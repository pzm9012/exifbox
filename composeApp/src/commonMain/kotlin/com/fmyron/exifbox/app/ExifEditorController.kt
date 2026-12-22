package com.fmyron.exifbox.app

import com.fmyron.exifbox.i18n.appStrings
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fmyron.exifbox.domain.BackgroundTaskGuard
import com.fmyron.exifbox.domain.BackgroundTaskSession
import com.fmyron.exifbox.domain.HistoryLoadResult
import com.fmyron.exifbox.domain.HistoryRetentionPolicy
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.NoOpBackgroundTaskGuard
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.SaveErrorCodes
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.BatchTimePlanResult
import com.fmyron.exifbox.domain.usecase.ExifClonePlanner
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.SavePlanner
import com.fmyron.exifbox.domain.usecase.currentEpochMillis
import com.fmyron.exifbox.domain.usecase.currentUtcOffsetMinutes
import com.fmyron.exifbox.ui.workbench.DEFAULT_PRIVACY_OPTIONS
import com.fmyron.exifbox.ui.workbench.HistoryBatchFactory
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import com.fmyron.exifbox.ui.workbench.WorkbenchUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 编辑器核心状态控制器：集中管理工作台状态、撤销/重做、加载/保存/回滚编排与并发保护，
 * 避免在根 Composable 中堆叠业务逻辑。
 */
@Stable
class ExifEditorController(
    private val repository: PlatformExifRepository,
    private val scope: CoroutineScope,
    initialPickerMode: PhotoPickerMode = PhotoPickerMode.APPLICATION,
    initialSaveModePreference: SaveModePreference = SaveModePreference.ASK_EVERY_TIME,
    private val historyStore: HistoryStore? = null,
    private val backgroundTaskGuard: BackgroundTaskGuard = NoOpBackgroundTaskGuard,
    private val clockEpochMs: () -> Long = ::currentEpochMillis,
    private val onShowToast: (String) -> Unit = {},
) {
    var state by mutableStateOf(WorkbenchUiState())
        private set

    var pickerMode by mutableStateOf(initialPickerMode)
        private set

    var saveModePreference by mutableStateOf(initialSaveModePreference)
        private set

    var showDiscardDialog by mutableStateOf(false)
        private set

    var cloneTargetAssets by mutableStateOf<List<PhotoAssetRef>>(emptyList())
        private set

    var cloneSelectedItemIds by mutableStateOf<Set<String>?>(null)
        private set

    var showCloneSaveSheet by mutableStateOf(false)
        private set

    private data class PendingSharedImport(
        val assets: List<PhotoAssetRef>,
        val onResetToRoot: () -> Unit,
        val onLoaded: () -> Unit,
        val onHandled: (List<PhotoAssetRef>) -> Unit,
    )

    private var appendNextSelection: Boolean = false
    private var galleryPickForClone: Boolean = false
    private var pendingClonePatch: MetadataPatch? = null
    private var batchIdCounter: Long = 0L
    private var loadGeneration: Long = 0L
    private var lastSharedImportEventId: Long? = null
    private var pendingSharedImport: PendingSharedImport? = null
    private val historySaveMutex = Mutex()
    /** 当前批次的保活会话；历史落盘完成后才释放（见 releaseBackgroundSession）。 */
    private var activeBackgroundSession: BackgroundTaskSession? = null
    private var latestHistoryToPersist: List<HistoryBatchSummary>? = null
    private var historyClearedByUser: Boolean = false
    private var historyPersistenceBlocked = false
    /** 历史页提示是否属于持久性告警（损坏隔离/落盘失败），退出编辑页后仍需保留。 */
    private var historyNoticePersistent = false

    private val historyLoadJob: Job? = historyStore?.let { store ->
        scope.launch {
            val result = try {
                store.load()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                HistoryLoadResult.Unreadable
            }
            if (historyClearedByUser) return@launch
            if (result == HistoryLoadResult.Unreadable) {
                historyPersistenceBlocked = true
                historyNoticePersistent = true
                state = state.copy(historyNotice = appStrings().historyReadFailedNotice)
                return@launch
            }
            if (result is HistoryLoadResult.Corrupted) {
                // 坏文件若能隔离就照常开新记录；隔离不了则禁止覆盖，避免把唯一一份记录整份写掉
                historyNoticePersistent = true
                if (result.quarantinedPath == null) {
                    historyPersistenceBlocked = true
                    state = state.copy(historyNotice = appStrings().historyUnreadableNotice)
                } else {
                    state = state.copy(
                        historyNotice = appStrings().historyCorruptedQuarantinedNotice(result.quarantinedPath),
                    )
                }
                return@launch
            }
            val loaded = (result as? HistoryLoadResult.Loaded)?.batches ?: return@launch
            if (historyClearedByUser || loaded.isEmpty()) return@launch
            val now = clockEpochMs()
            val prunedLoaded = HistoryRetentionPolicy.prune(loaded, now)
            val hadInMemoryBatches = state.historyBatches.isNotEmpty()
            // 合并启动异步加载期间可能新产生的内存批次，避免互相覆盖
            val merged = HistoryRetentionPolicy.prune(
                (state.historyBatches + prunedLoaded).distinctBy { it.batchId },
                now,
            )
            state = state.copy(historyBatches = merged)
            if (hadInMemoryBatches || prunedLoaded.size != loaded.size) {
                latestHistoryToPersist = merged
                withContext(NonCancellable) {
                    historySaveMutex.withLock {
                        val snapshot = latestHistoryToPersist ?: return@withLock
                        try {
                            store.saveBatches(snapshot)
                        } catch (_: Throwable) {
                            // 落盘失败不阻断启动流程
                        }
                    }
                }
            }
        }
    }

    private fun nextBatchId(nowEpochMs: Long): String {
        batchIdCounter += 1L
        return "batch_${nowEpochMs}_$batchIdCounter"
    }

    private fun formatBatchTimestamp(nowEpochMs: Long): String {
        if (nowEpochMs <= 0L) return appStrings().justNow
        val exif = ExifDateTimeUtils.formatEpochMillisToExif(nowEpochMs, currentUtcOffsetMinutes())
        // "2026:12:08 10:35:12" -> "2026-12-08 10:35"
        return if (exif.length >= 16) {
            "${exif.substring(0, 4)}-${exif.substring(5, 7)}-${exif.substring(8, 10)} ${exif.substring(11, 16)}"
        } else {
            appStrings().justNow
        }
    }

    /**
     * 在 [NonCancellable] 上下文中串行落盘：
     * - 先等待冷启动加载完成，防止早到的保存覆盖磁盘上尚未读出的旧历史；
     * - 取消/退出页面时仍能把已写成功的照片安全落盘，避免丢账。
     */
    private suspend fun persistHistoryNow(batches: List<HistoryBatchSummary>) {
        val store = historyStore ?: return
        latestHistoryToPersist = batches
        // 读不出旧记录又没能隔离坏文件：这次不覆盖，磁盘上的唯一副本还在
        if (historyPersistenceBlocked && !historyClearedByUser) return
        withContext(NonCancellable) {
            historyLoadJob?.join()
            if (historyPersistenceBlocked && !historyClearedByUser) return@withContext
            historySaveMutex.withLock {
                val snapshot = latestHistoryToPersist ?: return@withLock
                try {
                    store.saveBatches(snapshot)
                    if (state.historyNotice == appStrings().historyPersistFailedNotice) {
                        historyNoticePersistent = false
                        state = state.copy(historyNotice = null)
                    }
                } catch (_: Throwable) {
                    // 不能静默：写入成功但历史没落盘，重启后这批修改就撤销不了
                    historyNoticePersistent = true
                    state = state.copy(historyNotice = appStrings().historyPersistFailedNotice)
                }
            }
        }
    }

    private fun persistHistory(batches: List<HistoryBatchSummary>) {
        if (historyStore == null) return
        latestHistoryToPersist = batches
        scope.launch { persistHistoryNow(batches) }
    }

    /**
     * 释放当前批次的保活会话。
     *
     * 必须在历史落盘之后调用：iOS 的 `endBackgroundTask` 一旦提前调用，系统就会挂起进程，
     * 「照片已改、历史没写」会让重启后撤不回来。所有写入/撤销路径的结束处都要经过这里。
     */
    private fun releaseBackgroundSession() {
        val session = activeBackgroundSession ?: return
        activeBackgroundSession = null
        session.finish()
    }

    private fun clearCloneState() {
        galleryPickForClone = false
        cloneTargetAssets = emptyList()
        cloneSelectedItemIds = null
        pendingClonePatch = null
        showCloneSaveSheet = false
    }

    fun updateCloneSelectedItemIds(ids: Set<String>) {
        if (state.isProcessing) return
        cloneSelectedItemIds = ids
    }

    private fun drainPendingSharedImport() {
        val pending = pendingSharedImport ?: return
        if (state.isProcessing) return
        pendingSharedImport = null
        pending.onResetToRoot()
        appendNextSelection = false
        clearCloneState()
        loadAssets(
            assets = pending.assets,
            append = false,
            onLoaded = pending.onLoaded,
            onSettled = { pending.onHandled(pending.assets) },
        )
    }

    fun syncPickerMode(mode: PhotoPickerMode?) {
        if (mode != null) {
            pickerMode = mode
        }
    }

    fun updatePickerMode(mode: PhotoPickerMode, onPersist: ((PhotoPickerMode) -> Unit)?) {
        pickerMode = mode
        onPersist?.invoke(mode)
    }

    fun syncSaveModePreference(preference: SaveModePreference?) {
        if (preference != null) {
            saveModePreference = preference
        }
    }

    fun updateSaveModePreference(
        preference: SaveModePreference,
        onPersist: ((SaveModePreference) -> Unit)? = null,
    ) {
        saveModePreference = preference
        onPersist?.invoke(preference)
    }

    fun loadAssets(
        assets: List<PhotoAssetRef>,
        append: Boolean = false,
        onLoaded: () -> Unit,
        /** 加载真正结束（成功进入选区或全部失败）时回调；取消不回调。分享导入用它做「消费后确认」。 */
        onSettled: (() -> Unit)? = null,
    ) {
        if (assets.isEmpty() || state.isProcessing) return
        startLoading(assets, append, onLoaded, onSettled)
    }

    /** 实际启动加载；[dispatchPicker] 的挂起选图窗口已持有 isProcessing 时由其直接调用。 */
    private fun startLoading(
        assets: List<PhotoAssetRef>,
        append: Boolean,
        onLoaded: () -> Unit,
        onSettled: (() -> Unit)? = null,
    ) {
        val token = ++loadGeneration
        state = state.copy(
            isProcessing = true,
            cloudDownloadProgress = null,
            statusMessage = appStrings().loadingPhotosStatus(assets.size),
        )
        scope.launch {
            var failedCount = 0
            var firstError: String? = null
            val loaded = try {
                assets.mapNotNull { asset ->
                    try {
                        repository.readMetadata(asset) { progress ->
                            // iOS 的 iCloud 下载进度回调跑在 PhotoKit 自有队列：
                            // 切回 controller scope 更新，并用加载令牌拦截结束/取消后的晚到回调
                            scope.launch {
                                if (token == loadGeneration) {
                                    state = state.copy(cloudDownloadProgress = progress)
                                }
                            }
                        }
                    } catch (ce: CancellationException) {
                        state = state.copy(isProcessing = false, cloudDownloadProgress = null)
                        throw ce
                    } catch (throwable: Throwable) {
                        failedCount += 1
                        if (firstError == null) firstError = throwable.message
                        null
                    }
                }
            } finally {
                // 结束或取消后使本次令牌失效，防止结果回调之后晚到的进度回调把 cloudDownloadProgress 写回非空
                if (loadGeneration == token) loadGeneration += 1
            }

            if (loaded.isEmpty()) {
                val failMsg = appStrings().loadPhotosFailedStatus(failedCount, firstError)
                state = state.copy(
                    isProcessing = false,
                    cloudDownloadProgress = null,
                    statusMessage = failMsg,
                )
                onShowToast(failMsg)
                // 全部读取失败也算「已消费」：这些文件重投也不会成功，确认后交给 TTL 清理
                onSettled?.invoke()
                drainPendingSharedImport()
                return@launch
            }

            val effectiveAppend = append && state.selectedBundles.isNotEmpty()
            val merged = if (effectiveAppend) {
                (state.selectedBundles + loaded).distinctBy { it.asset.id }
            } else {
                loaded
            }
            // 部分失败后追加新照片时保留已失败照片的冻结目标时间，同时清空顺序计划，
            // 避免新照片参与重编号与冻结项撞时间，也避免旧失败项丢失待重试时间
            val hadFrozenRetry = effectiveAppend && state.batchTimeRetryTargets.isNotEmpty()
            state = state.copy(
                selectedBundles = merged,
                pendingPatch = if (effectiveAppend) state.pendingPatch else MetadataPatch(),
                batchTimePlan = if (effectiveAppend && !hadFrozenRetry) state.batchTimePlan else null,
                batchTimeRetryTargets = if (effectiveAppend) state.batchTimeRetryTargets else emptyMap(),
                undoStack = if (effectiveAppend) state.undoStack else emptyList(),
                redoStack = if (effectiveAppend) state.redoStack else emptyList(),
                // 换一批照片时把隐私清理勾选复位，避免弹窗沿用上一批的选择
                selectedPrivacyOptions = if (effectiveAppend) {
                    state.selectedPrivacyOptions
                } else {
                    DEFAULT_PRIVACY_OPTIONS
                },
                isProcessing = false,
                cloudDownloadProgress = null,
                statusMessage = appStrings().loadedPhotosStatus(effectiveAppend, loaded.size, failedCount, firstError),
            )
            onLoaded()
            onSettled?.invoke()
            drainPendingSharedImport()
        }
    }

    fun openPhotoPicker(
        append: Boolean,
        photoPicker: PlatformPhotoPicker?,
        hasGallerySource: Boolean,
        onOpenGallery: () -> Unit,
        onLoaded: () -> Unit,
    ) {
        if (state.isProcessing) return
        appendNextSelection = append
        dispatchPicker(
            photoPicker = photoPicker,
            hasGallerySource = hasGallerySource,
            onOpenGallery = onOpenGallery,
            onPicked = { picked ->
                if (picked.isEmpty()) {
                    // 用户取消选图：只复位挂起窗口的守卫，不动现有选区与编辑栈
                    state = state.copy(isProcessing = false)
                } else {
                    startLoading(picked, append, onLoaded)
                }
            },
        )
    }

    fun consumeGallerySelection(
        assets: List<PhotoAssetRef>,
        onPopGallery: () -> Unit,
        onLoaded: () -> Unit,
    ) {
        if (galleryPickForClone) {
            galleryPickForClone = false
            onPopGallery()
            applyCloneTargetSelection(assets)
            return
        }
        val append = appendNextSelection
        appendNextSelection = false
        if (assets.isEmpty()) {
            onPopGallery()
            return
        }
        // 等元数据读取完成并提交最终 state 后再执行单次页面切换，
        // 避免先 pop 回首页再中途打断动画推入编辑页造成双动画掉帧。
        loadAssets(
            assets = assets,
            append = append,
            onLoaded = {
                if (append) {
                    onPopGallery()
                } else {
                    onLoaded()
                }
            },
        )
    }

    fun cancelGallerySelection() {
        appendNextSelection = false
        galleryPickForClone = false
    }

    fun openCloneExif() {
        clearCloneState()
    }

    private fun applyCloneTargetSelection(picked: List<PhotoAssetRef>) {
        if (picked.isEmpty()) return
        val sourceAsset = state.primaryBundle?.asset
        if (sourceAsset == null) {
            cloneTargetAssets = picked
            return
        }
        val filtered = picked.filterNot { ExifClonePlanner.isSamePhoto(it, sourceAsset) }
        when {
            filtered.isEmpty() -> {
                onShowToast(appStrings().cloneTargetSameAsSourceToast)
            }
            filtered.size < picked.size -> {
                cloneTargetAssets = filtered
                onShowToast(appStrings().cloneTargetAutoExcludedToast)
            }
            else -> {
                cloneTargetAssets = filtered
            }
        }
    }

    fun openCloneTargetPicker(
        photoPicker: PlatformPhotoPicker?,
        hasGallerySource: Boolean,
        onOpenGallery: () -> Unit,
    ) {
        if (state.isProcessing) return
        dispatchPicker(
            photoPicker = photoPicker,
            hasGallerySource = hasGallerySource,
            onOpenGallery = {
                galleryPickForClone = true
                onOpenGallery()
            },
            onPicked = { picked ->
                applyCloneTargetSelection(picked)
                state = state.copy(isProcessing = false)
            },
        )
    }

    /**
     * 选图入口的统一分派（此前在 [openPhotoPicker] / [openCloneTargetPicker] 各写一遍 5 分支）。
     *
     * 文件选择器 / 系统照片选择器是挂起调用：窗口挂起期间先行置位 isProcessing，
     * 防止再次点出第二个选择器或并发编辑（此前 isProcessing 要等选择器返回后才置位，
     * 挂起窗口内完全不设防）。[onPicked] 在选图返回后执行，负责消费结果并复位 isProcessing。
     */
    private fun dispatchPicker(
        photoPicker: PlatformPhotoPicker?,
        hasGallerySource: Boolean,
        onOpenGallery: () -> Unit,
        onPicked: (List<PhotoAssetRef>) -> Unit,
    ) {
        val suspendPick: (suspend () -> List<PhotoAssetRef>)? = when {
            pickerMode == PhotoPickerMode.DOCUMENTS && photoPicker != null -> photoPicker::pickDocuments
            pickerMode == PhotoPickerMode.APPLICATION && hasGallerySource -> null
            pickerMode == PhotoPickerMode.SYSTEM && photoPicker != null -> photoPicker::pickPhotos
            hasGallerySource -> null
            photoPicker != null -> photoPicker::pickPhotos
            else -> null
        }
        if (suspendPick == null) {
            // 应用内置相册：导航进相册页选图（相册页自身持有交互守卫）
            if (hasGallerySource) onOpenGallery()
            return
        }
        state = state.copy(isProcessing = true)
        scope.launch {
            val picked = try {
                suspendPick()
            } catch (ce: CancellationException) {
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                // 选择器宿主异常也要可解释并复位守卫，不能卡死或闪退
                state = state.copy(isProcessing = false)
                onShowToast(appStrings().photoPickerFailedToast(throwable.message))
                drainPendingSharedImport()
                return@launch
            }
            onPicked(picked)
            // 选图取消：onPicked 已复位守卫，此刻必须放行排队中的分享导入，
            // 否则会一直搁置到下一次保存/加载（授权后重选又取消是最容易踩到的路径）
            if (picked.isEmpty()) drainPendingSharedImport()
        }
    }

    fun canModifyCloneTargets(patch: MetadataPatch? = pendingClonePatch): Boolean {
        if (cloneTargetAssets.isEmpty()) return false
        // 与 cloneInPlaceDisableReason 同源，避免「iOS 只许时间/定位」的判断出现两份漂移
        return cloneInPlaceDisableReason(patch) == null
    }

    fun cloneInPlaceDisableReason(patch: MetadataPatch? = pendingClonePatch): String? {
        if (cloneTargetAssets.any { !it.canModifyOriginal }) {
            return appStrings().cloneTargetsReadOnlyReason
        }
        if (!repository.supportsInPlaceExifEdit && (patch == null || !patch.isTimeOrLocationOnly())) {
            return appStrings().inPlaceIosLimitedReason
        }
        return null
    }

    fun requestApplyClone(patch: MetadataPatch, onComplete: () -> Unit) {
        if (state.isProcessing) return
        if (cloneTargetAssets.isEmpty() || !patch.hasWritableChanges()) return
        val sourceAsset = state.primaryBundle?.asset
        if (sourceAsset != null && cloneTargetAssets.any { ExifClonePlanner.isSamePhoto(it, sourceAsset) }) {
            onShowToast(appStrings().cloneTargetSameAsSourceToast)
            return
        }
        pendingClonePatch = patch
        when (saveModePreference) {
            SaveModePreference.ASK_EVERY_TIME -> {
                showCloneSaveSheet = true
            }
            SaveModePreference.MODIFY_ORIGINAL -> {
                if (canModifyCloneTargets()) {
                    confirmCloneSave(SaveMode.MODIFY_ORIGINAL, onComplete)
                } else {
                    showCloneSaveSheet = true
                }
            }
            SaveModePreference.SAVE_AS_NEW -> {
                confirmCloneSave(SaveMode.SAVE_AS_NEW, onComplete)
            }
        }
    }

    fun dismissCloneSaveSheet() {
        showCloneSaveSheet = false
        pendingClonePatch = null
    }

    fun confirmCloneSave(mode: SaveMode, onComplete: () -> Unit) {
        if (state.isProcessing) return
        val patch = pendingClonePatch ?: return
        val targets = cloneTargetAssets
        if (targets.isEmpty()) return

        showCloneSaveSheet = false
        state = state.copy(isProcessing = true, statusMessage = appStrings().cloningExifStatus)
        scope.launch {
            try {
                // 铁律 6：另存新图同样要申请写权限 —— Android 8/9 向 MediaStore 插入新图
                // 仍需 WRITE_EXTERNAL_STORAGE（此前只在修改原图时申请，另存首写会直接失败）
                val granted = repository.requestWritePermission(targets, mode)
                if (!granted) {
                    pendingClonePatch = null
                    state = state.copy(isProcessing = false, statusMessage = appStrings().userCancelledWritePermissionStatus)
                    onShowToast(
                        if (mode == SaveMode.SAVE_AS_NEW) {
                            appStrings().saveAsNewPermissionDeniedToast
                        } else {
                            appStrings().clonePermissionDeniedToast
                        },
                    )
                    drainPendingSharedImport()
                    return@launch
                }

                // 修改原图前先读取目标照片快照；快照读取失败的目标跳过写入，避免改写原图后无法撤销
                val beforeSnapshots = mutableMapOf<String, PhotoMetadataBundle>()
                val snapshotFailures = mutableMapOf<String, String>()
                if (mode == SaveMode.MODIFY_ORIGINAL) {
                    targets.forEach { asset ->
                        try {
                            beforeSnapshots[asset.id] = repository.readMetadata(asset)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (throwable: Throwable) {
                            snapshotFailures[asset.id] = throwable.message?.takeIf { it.isNotBlank() }
                                ?: appStrings().writeFailedDefault
                        }
                    }
                }

                // 逐张写入并即时记录结果：取消与未预期异常都落成记录，
                // 已写入的照片才走得进历史（此前只捕获取消，未预期异常会整批丢账）
                val failureByAsset = snapshotFailures.mapValues { (assetId, reason) ->
                    SaveResult(
                        assetId = assetId,
                        success = false,
                        errorCode = SaveErrorCodes.SNAPSHOT_READ_FAILED,
                        errorMessage = reason,
                    )
                }
                val writableTargets = targets.filterNot { it.id in snapshotFailures }
                val keepAliveSession = backgroundTaskGuard.beginBatchTask(
                    title = appStrings().cloningExifStatus,
                    totalCount = writableTargets.size,
                )
                activeBackgroundSession = keepAliveSession
                val (writeAttempts, cancelled, pausedForBackground) = try {
                    writeAssets(
                        writes = writableTargets.map { it to patch },
                        mode = mode,
                        shouldPause = { keepAliveSession.isExpiring },
                        onItemFinished = { completed, total -> keepAliveSession.updateProgress(completed, total) },
                    )
                } catch (t: Throwable) {
                    releaseBackgroundSession()
                    throw t
                }
                val writeResultByAsset = writeAttempts.mapNotNull { it.result }.associateBy { it.assetId }
                val results = targets.mapNotNull { asset ->
                    failureByAsset[asset.id] ?: writeResultByAsset[asset.id]
                }

                val successCount = results.count { it.success }
                val failCount = results.size - successCount
                val firstError = results.firstOrNull { !it.success }?.errorMessage
                val warnings = results.mapNotNull { it.warningMessage }
                val succeededIds = results.filter { it.success }.map { it.assetId }.toSet()

                val succeededSnapshots = targets.mapNotNull { asset ->
                    if (asset.id in succeededIds) beforeSnapshots[asset.id] else null
                }
                val historyNow = clockEpochMs()
                val updatedHistory = if (mode == SaveMode.MODIFY_ORIGINAL && succeededSnapshots.isNotEmpty()) {
                    // 与保存路径同源：撤销只回写本批次真正写过的标签，
                    // 否则克隆批次的撤销会按快照全量回写，覆盖后续批次改过的作者/软件等字段
                    val cloneBatch = HistoryBatchFactory.build(
                        batchId = nextBatchId(historyNow),
                        title = if (succeededSnapshots.size == 1) {
                            succeededSnapshots.first().asset.fileName
                        } else {
                            appStrings().cloneBatchHistoryTitle(succeededSnapshots.size)
                        },
                        timestampLabel = formatBatchTimestamp(historyNow),
                        createdAtEpochMs = historyNow,
                        succeededBundles = succeededSnapshots,
                        patchByAssetId = succeededSnapshots.associate { it.asset.id to patch },
                        resultByAssetId = writeResultByAsset,
                        badgeLabel = appStrings().cloneBadgeLabel,
                    )
                    HistoryRetentionPolicy.prune(listOf(cloneBatch) + state.historyBatches, historyNow)
                } else {
                    state.historyBatches
                }
                val historyChanged = updatedHistory !== state.historyBatches

                if (cancelled != null) {
                    // 已完成的写入先入历史并同步落盘（NonCancellable），scope 被取消后也不丢账；
                    // 目标集合只移除成功项，失败与未处理的留着下次重试，否则静默消失
                    cloneTargetAssets = targets.filterNot { it.id in succeededIds }
                    state = state.copy(
                        isProcessing = false,
                        historyBatches = updatedHistory,
                    )
                    if (historyChanged) persistHistoryNow(updatedHistory)
                    releaseBackgroundSession()
                    throw cancelled
                }

                if (pausedForBackground) {
                    // 只移除成功项：失败项和还没轮到的都留在目标集合里，重试才有意义
                    val remainingTargets = targets.filterNot { it.id in succeededIds }
                    val pauseMsg = appStrings().clonePausedForBackgroundStatus(successCount, remainingTargets.size)
                    cloneTargetAssets = remainingTargets
                    state = state.copy(
                        isProcessing = false,
                        historyBatches = updatedHistory,
                        statusMessage = pauseMsg,
                    )
                    if (historyChanged) persistHistoryNow(updatedHistory)
                    releaseBackgroundSession()
                    onShowToast(pauseMsg)
                    drainPendingSharedImport()
                    return@launch
                }

                // 若目标照片恰好也在当前编辑选区中，重读刷新避免展示旧值；
                // 重读失败计入警告（不能静默），取消先记账、历史提交后再透传
                var refreshCancelled: CancellationException? = null
                var refreshFailures = 0
                val refreshedSelection = if (mode == SaveMode.MODIFY_ORIGINAL && succeededIds.isNotEmpty()) {
                    val outcome = refreshBundles(
                        bundles = state.selectedBundles,
                        shouldRefresh = { it.asset.id in succeededIds },
                        read = { asset -> repository.readMetadata(asset) },
                    )
                    refreshCancelled = outcome.cancelled
                    refreshFailures = outcome.failureCount
                    outcome.bundles
                } else {
                    state.selectedBundles
                }

                val allWarnings = warnings + listOfNotNull(
                    appStrings().refreshFailedWarning(refreshFailures).takeIf { refreshFailures > 0 },
                )
                val resultMsg = appStrings().cloneCompletedStatus(successCount, failCount, firstError, allWarnings)

                pendingClonePatch = null
                state = state.copy(
                    selectedBundles = refreshedSelection,
                    isProcessing = false,
                    historyBatches = updatedHistory,
                    statusMessage = resultMsg,
                )
                if (historyChanged) persistHistoryNow(updatedHistory)
                releaseBackgroundSession()
                toastOutcome(
                    successCount = successCount,
                    failCount = failCount,
                    warnings = allWarnings,
                    firstError = firstError,
                    successToast = { count -> appStrings().cloneSuccessToast(count) },
                    failedToast = { reason -> appStrings().cloneFailedToast(reason) },
                )
                if (failCount == 0 && successCount > 0) {
                    onComplete()
                }
                drainPendingSharedImport()
                // 历史与选区已提交，这里才把收尾阶段的取消透传出去
                refreshCancelled?.let { throw it }
            } catch (ce: CancellationException) {
                pendingClonePatch = null
                releaseBackgroundSession()
                // 取消要把「正在克隆…」清掉：否则界面停在处理中样式的文案上
                state = state.copy(isProcessing = false, statusMessage = null)
                throw ce
            } catch (throwable: Throwable) {
                pendingClonePatch = null
                releaseBackgroundSession()
                val reason = throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeExceptionDefault
                state = state.copy(isProcessing = false, statusMessage = appStrings().cloneFailedStatus(reason))
                onShowToast(appStrings().cloneFailedToast(reason))
                drainPendingSharedImport()
            }
        }
    }

    fun handleSharedImport(
        assets: List<PhotoAssetRef>,
        onResetToRoot: () -> Unit,
        onLoaded: () -> Unit,
        eventId: Long? = null,
        /** 这批分享真正加载结束（成功或全部失败）后调用；iOS 用它把文件名写进持久化去重名单。 */
        onHandled: (List<PhotoAssetRef>) -> Unit = {},
    ) {
        if (eventId != null) {
            // 事件源（Android 的 mutableState / iOS 的 StateFlow）消费后不会清空：切主题会重建
            // 主题内容子树，同一个事件会重放一次，这里按 eventId 去重，避免静默重置当前编辑会话。
            if (eventId == lastSharedImportEventId) return
            lastSharedImportEventId = eventId
        }
        if (assets.isEmpty()) return
        if (state.isProcessing) {
            pendingSharedImport = PendingSharedImport(
                assets = assets,
                onResetToRoot = onResetToRoot,
                onLoaded = onLoaded,
                onHandled = onHandled,
            )
            return
        }
        pendingSharedImport = null
        onResetToRoot()
        appendNextSelection = false
        clearCloneState()
        loadAssets(
            assets = assets,
            append = false,
            onLoaded = onLoaded,
            onSettled = { onHandled(assets) },
        )
    }

    fun discardEditorAndHome(onNavigateHome: () -> Unit) {
        showDiscardDialog = false
        appendNextSelection = false
        clearCloneState()
        state = WorkbenchUiState(
            historyBatches = state.historyBatches,
            historyNotice = if (historyNoticePersistent) state.historyNotice else null,
        )
        onNavigateHome()
    }

    fun requestExitEditor(onNavigateHome: () -> Unit) {
        if (state.isProcessing) return
        if (state.hasPendingChanges) {
            showDiscardDialog = true
        } else {
            discardEditorAndHome(onNavigateHome)
        }
    }

    fun dismissDiscardDialog() {
        showDiscardDialog = false
    }

    fun undo() {
        if (state.isProcessing) return
        state = state.undoEdit().syncPrivacySelection()
    }

    fun redo() {
        if (state.isProcessing) return
        state = state.redoEdit().syncPrivacySelection()
    }

    /** 撤销/重做把待清理项一起回滚后，弹窗勾选也要跟着复位，否则与卡片展示不一致。 */
    private fun WorkbenchUiState.syncPrivacySelection(): WorkbenchUiState =
        if (hasPrivacyPending) this else copy(selectedPrivacyOptions = DEFAULT_PRIVACY_OPTIONS)

    fun openTimeSheet() {
        state = state.copy(showTimeSheet = true)
    }

    fun dismissTimeSheet() {
        state = state.copy(showTimeSheet = false)
    }

    fun openLocationDialog() {
        state = state.copy(showLocationDialog = true)
    }

    fun dismissLocationDialog() {
        state = state.copy(showLocationDialog = false)
    }

    fun openArtistDialog() {
        state = state.copy(showArtistDialog = true)
    }

    fun dismissArtistDialog() {
        state = state.copy(showArtistDialog = false)
    }

    fun openSoftwareDialog() {
        state = state.copy(showSoftwareDialog = true)
    }

    fun dismissSoftwareDialog() {
        state = state.copy(showSoftwareDialog = false)
    }

    fun openPrivacySheet() {
        state = state.copy(showPrivacySheet = true)
    }

    fun dismissPrivacySheet() {
        state = state.copy(showPrivacySheet = false)
    }

    fun openSaveSheet() {
        if (state.isProcessing) return
        when (saveModePreference) {
            SaveModePreference.ASK_EVERY_TIME -> {
                state = state.copy(showSaveSheet = true)
            }
            SaveModePreference.MODIFY_ORIGINAL -> {
                if (state.canModifyOriginalForEdit(repository.supportsInPlaceExifEdit)) {
                    confirmSave(SaveMode.MODIFY_ORIGINAL)
                } else {
                    state = state.copy(showSaveSheet = true)
                }
            }
            SaveModePreference.SAVE_AS_NEW -> {
                confirmSave(SaveMode.SAVE_AS_NEW)
            }
        }
    }

    fun dismissSaveSheet() {
        state = state.copy(showSaveSheet = false)
    }

    fun exportStaticPhoto() {
        if (state.isProcessing) return
        val asset = state.primaryBundle?.asset?.takeIf { state.canExportStaticPhoto } ?: return
        // 导出始终基于原图；有未保存草稿时先提示，避免用户以为当前编辑会被一并存下（保留一键导出）
        if (state.hasPendingChanges) {
            onShowToast(appStrings().exportStaticPendingChangesHint)
        }
        state = state.copy(
            isProcessing = true,
            statusMessage = appStrings().exportingStaticPhotoStatus,
        )
        scope.launch {
            try {
                val granted = repository.requestWritePermission(listOf(asset), SaveMode.SAVE_AS_NEW)
                if (!granted) {
                    state = state.copy(
                        isProcessing = false,
                        statusMessage = appStrings().userCancelledWritePermissionStatus,
                    )
                    onShowToast(appStrings().saveAsNewPermissionDeniedToast)
                    drainPendingSharedImport()
                    return@launch
                }

                // 导出是提交型操作：一旦进入仓储导出阶段，源照片就可能已写入相册。
                // 放进 NonCancellable，页面 scope 被取消时仍要等导出完成并把结果写回状态/提示，
                // 否则用户以为没导出（或一直卡在导出中）而重试，留下重复副本（同 I12 / BatchWrite）。
                withContext(NonCancellable) {
                    try {
                        val result = repository.exportStaticPhoto(asset)
                        if (result.success) {
                            val completedMsg = appStrings().exportStaticCompletedStatus(result.warningMessage)
                            state = state.copy(
                                isProcessing = false,
                                statusMessage = completedMsg,
                            )
                            // 存在 XMP 清理警告时 Toast 同步透出，避免降级提示被折叠在底部状态文字里（铁律 6）
                            onShowToast(
                                if (result.warningMessage != null) {
                                    completedMsg
                                } else {
                                    appStrings().exportStaticSuccessToast
                                },
                            )
                        } else {
                            val reason = result.errorMessage?.takeIf { it.isNotBlank() }
                                ?: appStrings().writeFailedDefault
                            state = state.copy(
                                isProcessing = false,
                                statusMessage = appStrings().exportStaticFailedStatus(reason),
                            )
                            onShowToast(appStrings().exportStaticFailedToast(reason))
                        }
                    } catch (ce: CancellationException) {
                        state = state.copy(isProcessing = false)
                        throw ce
                    } catch (throwable: Throwable) {
                        val reason = throwable.message?.takeIf { it.isNotBlank() }
                            ?: appStrings().writeFailedDefault
                        state = state.copy(
                            isProcessing = false,
                            statusMessage = appStrings().exportStaticFailedStatus(reason),
                        )
                        onShowToast(appStrings().exportStaticFailedToast(reason))
                    }
                }
                drainPendingSharedImport()
            } catch (ce: CancellationException) {
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                val reason = throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                state = state.copy(
                    isProcessing = false,
                    statusMessage = appStrings().exportStaticFailedStatus(reason),
                )
                onShowToast(appStrings().exportStaticFailedToast(reason))
                drainPendingSharedImport()
            }
        }
    }

    /**
     * 主动申请相册读写权限，成功后交给调用方重新选图（iOS 只读副本走的就是这条路）。
     *
     * 重新读一次元数据无法让已下载的只读副本变成可写 —— 副本没有 `assetIdentifier`，
     * 只有重新从相册选一次才可能拿到可原地写的 `PHAsset`，所以这里只负责授权，重选由 UI 触发。
     */
    fun requestAlbumAccessAndRepick(onGranted: () -> Unit) {
        if (state.isProcessing) return
        val assets = state.selectedBundles.map { it.asset }
        if (assets.isEmpty()) {
            onGranted()
            return
        }
        state = state.copy(isProcessing = true)
        scope.launch {
            var granted = false
            var failureReason: String? = null
            try {
                granted = repository.requestWritePermission(assets, SaveMode.MODIFY_ORIGINAL)
            } catch (ce: CancellationException) {
                state = state.copy(isProcessing = false)
                throw ce
            } catch (t: Throwable) {
                // 铁律 6：授权宿主异常要和「用户拒绝」区分开，不能一律按拒绝提示
                failureReason = t.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
            }
            state = state.copy(isProcessing = false)
            when {
                // 授权成功：交给调用方重选。分享队列的放行由选图返回负责（取消走
                // dispatchPicker 的空结果分支，成功走 startLoading 末尾），这里不能 drain：
                // 重选会先同步置位 isProcessing，紧跟的 drain 必然空转。
                granted -> onGranted()
                failureReason != null -> {
                    onShowToast(appStrings().saveFailedToast(failureReason))
                    // 授权失败不会再有重选窗口，排队的分享导入必须现在放行
                    drainPendingSharedImport()
                }
                else -> {
                    onShowToast(appStrings().savePermissionDeniedToast)
                    drainPendingSharedImport()
                }
            }
        }
    }

    /** 统一的 pendingPatch 编辑入口：一律走 applyEdit 记撤销栈；[extra] 供批量时间等要连带改其它字段的编辑。 */
    private fun editPendingPatch(
        extra: WorkbenchUiState.() -> WorkbenchUiState = { this },
        transform: (MetadataPatch) -> MetadataPatch,
    ) {
        state = state.applyEdit(state.copy(pendingPatch = transform(state.pendingPatch)).extra())
    }

    fun toggleSyncAllTimes(checked: Boolean) {
        if (state.isProcessing) return
        editPendingPatch { it.copy(syncAllTimeFields = checked) }
    }

    fun toggleRenameToShootingTime(checked: Boolean) {
        if (state.isProcessing) return
        editPendingPatch { it.copy(renameToShootingTime = checked) }
    }

    fun applySingleTime(dateTime: String) {
        if (state.isProcessing) return
        editPendingPatch(
            transform = { it.copy(newDateTimeOriginal = dateTime.ifBlank { null }) },
            extra = {
                copy(
                    batchTimePlan = null,
                    batchTimeRetryTargets = emptyMap(),
                    statusMessage = appStrings().setUniformTimeStatus(dateTime),
                )
            },
        )
    }

    fun applyBatchTimePlan(plan: BatchTimePlan) {
        if (state.isProcessing) return
        val preview = BatchTimePlanner.compute(plan, state.selectedBundles)
        editPendingPatch(
            transform = { it.copy(newDateTimeOriginal = null) },
            extra = {
                copy(
                    batchTimePlan = plan,
                    batchTimeRetryTargets = emptyMap(),
                    statusMessage = appStrings().appliedBatchPlanStatus(plan.previewLabel(), preview.skippedCount),
                )
            },
        )
    }

    fun applyLocation(lat: Double, lon: Double) {
        if (state.isProcessing) return
        editPendingPatch { it.copy(clearLocation = false, newLatitudeWgs84 = lat, newLongitudeWgs84 = lon) }
    }

    fun clearLocation() {
        if (state.isProcessing) return
        editPendingPatch { it.copy(clearLocation = true, newLatitudeWgs84 = null, newLongitudeWgs84 = null) }
    }

    fun applyArtist(artist: String) {
        if (state.isProcessing) return
        editPendingPatch { it.copy(clearArtist = false, newArtist = artist) }
    }

    fun clearArtist() {
        if (state.isProcessing) return
        editPendingPatch { it.copy(clearArtist = true, newArtist = null) }
    }

    fun applySoftware(software: String) {
        if (state.isProcessing) return
        editPendingPatch { it.copy(clearSoftware = false, newSoftware = software) }
    }

    fun clearSoftware() {
        if (state.isProcessing) return
        editPendingPatch { it.copy(clearSoftware = true, newSoftware = null) }
    }

    fun setRawTagOverride(key: String, newValue: String) {
        if (state.isProcessing) return
        editPendingPatch { patch ->
            patch.copy(
                rawTagOverrides = patch.rawTagOverrides + (key to newValue),
                rawTagRemovals = patch.rawTagRemovals.filterNot { it == key },
            )
        }
    }

    fun markRawTagRemoval(key: String) {
        if (state.isProcessing) return
        editPendingPatch { patch ->
            patch.copy(
                rawTagOverrides = patch.rawTagOverrides - key,
                rawTagRemovals = (patch.rawTagRemovals + key).distinct(),
            )
        }
    }

    fun revertRawTag(key: String) {
        if (state.isProcessing) return
        editPendingPatch { patch ->
            patch.copy(
                rawTagOverrides = patch.rawTagOverrides - key,
                rawTagRemovals = patch.rawTagRemovals.filterNot { it == key },
            )
        }
    }

    fun togglePrivacyOption(option: PrivacyCleanOption, checked: Boolean) {
        if (state.isProcessing) return
        val current = state.selectedPrivacyOptions
        val updated = when {
            option == PrivacyCleanOption.ALL_METADATA && checked -> setOf(
                PrivacyCleanOption.LOCATION,
                PrivacyCleanOption.TIME,
                PrivacyCleanOption.DEVICE,
                PrivacyCleanOption.ALL_METADATA,
            )
            option == PrivacyCleanOption.ALL_METADATA && !checked -> emptySet()
            checked -> current + option
            else -> current - option - PrivacyCleanOption.ALL_METADATA
        }
        state = state.copy(selectedPrivacyOptions = updated)
    }

    fun confirmPrivacyClean(options: Set<PrivacyCleanOption>) {
        if (state.isProcessing) return
        if (options.isEmpty()) return
        val normalized = if (PrivacyCleanOption.ALL_METADATA in options) {
            setOf(PrivacyCleanOption.ALL_METADATA)
        } else {
            options
        }
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    privacyOptions = normalized,
                ),
            ),
        )
        openSaveSheet()
    }

    fun confirmSave(mode: SaveMode) {
        if (state.isProcessing) return
        val selected = state.selectedBundles
        val plan = state.batchTimePlan
        val planResult = plan?.let { BatchTimePlanner.compute(it, selected) }
        val retryTargets = state.batchTimeRetryTargets
        val basePatch = state.pendingPatch

        // 逐张组装（SavePlanner 纯函数，commonTest 可覆盖）：时间未匹配的照片仍写入
        // 定位/隐私/Tag 等其他修改；完全没有变更的照片不进入写入队列。
        val savePlan = SavePlanner.buildPlan(selected, basePatch, plan, planResult, retryTargets)
        val writes = savePlan.writes.map { it.bundle to it.patch }
        val skipped = savePlan.skipped

        if (writes.isEmpty()) {
            state = state.copy(
                isProcessing = false,
                statusMessage = appStrings().noWritableChangesStatus(skipped.size),
            )
            // 空保存也要放行排队的分享导入，否则分享进来的照片要等到下一次操作才会出现
            drainPendingSharedImport()
            return
        }

        state = state.copy(isProcessing = true, statusMessage = appStrings().savingStatus)
        scope.launch {
            try {
                executeSaveWrites(
                    mode = mode,
                    writes = writes,
                    skipped = skipped,
                    selected = selected,
                    plan = plan,
                    planResult = planResult,
                    retryTargets = retryTargets,
                    basePatch = basePatch,
                )
            } catch (ce: CancellationException) {
                // 取消透传；未预期异常兜底与克隆路径一致，保证 isProcessing 不会卡死
                releaseBackgroundSession()
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                releaseBackgroundSession()
                val reason = throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                state = state.copy(isProcessing = false, statusMessage = appStrings().saveFailedStatus(reason))
                onShowToast(appStrings().saveFailedToast(reason))
                drainPendingSharedImport()
            }
        }
    }

    /** [confirmSave] 的协程写入体；取消透传，未预期异常由调用方统一兜底。 */
    private suspend fun executeSaveWrites(
        mode: SaveMode,
        writes: List<Pair<PhotoMetadataBundle, MetadataPatch>>,
        skipped: List<PhotoMetadataBundle>,
        selected: List<PhotoMetadataBundle>,
        plan: BatchTimePlan?,
        planResult: BatchTimePlanResult?,
        retryTargets: Map<String, String>,
        basePatch: MetadataPatch,
    ) {
        val granted = repository.requestWritePermission(writes.map { it.first.asset }, mode)
        if (!granted) {
            state = state.copy(isProcessing = false, statusMessage = appStrings().userCancelledWritePermissionStatus)
            onShowToast(
                if (mode == SaveMode.SAVE_AS_NEW) {
                    appStrings().saveAsNewPermissionDeniedToast
                } else {
                    appStrings().savePermissionDeniedToast
                },
            )
            drainPendingSharedImport()
            return
        }

        // 逐张写入并即时保留结果：取消、后台时间将尽或未预期异常时，已写入的照片仍要进历史、留在失败重试之外
        val keepAliveSession = backgroundTaskGuard.beginBatchTask(
            title = appStrings().savingStatus,
            totalCount = writes.size,
        )
        activeBackgroundSession = keepAliveSession
        val (writeAttempts, cancelled, pausedForBackground) = try {
            writeAssets(
                writes = writes.map { it.first.asset to it.second },
                mode = mode,
                shouldPause = { keepAliveSession.isExpiring },
                onItemFinished = { completed, total -> keepAliveSession.updateProgress(completed, total) },
            )
        } catch (t: Throwable) {
            releaseBackgroundSession()
            throw t
        }
        val results = writeAttempts.mapNotNull { it.result }
        val processedWrites = writes.take(results.size)
        val attempts = processedWrites.zip(results)
        val succeededBundles = attempts.filter { it.second.success }.map { it.first.first }
        val failedBundles = attempts.filterNot { it.second.success }.map { it.first.first }
        // 取消后没来得及处理的照片仍要留在选区里，下次重试（尤其是另存）才不会重复写已成功的照片
        val unprocessedBundles = writes.drop(results.size).map { it.first }
        val successCount = succeededBundles.size
        val failCount = failedBundles.size + unprocessedBundles.size
        val firstError = results.firstOrNull { !it.success }?.errorMessage
        val warnings = results.mapNotNull { it.warningMessage }
        val patchByAssetId = writes.associate { it.first.asset.id to it.second }
        val resultByAssetId = results.associateBy { it.assetId }

        // 只有原地写才可能「重命名换 URI」；存为新图返回的 newAssetId 指向副本，
        // 拿它迁移历史会把老批次的撤销目标改到副本上（原图反而撤销不到）。
        val renamedUriByOldId = if (mode == SaveMode.MODIFY_ORIGINAL) {
            results.mapNotNull { res ->
                val newUri = res.newAssetId?.takeIf { it.isNotBlank() && it != res.assetId }
                if (res.success && newUri != null) res.assetId to newUri else null
            }.toMap()
        } else {
            emptyMap()
        }
        val historyNow = clockEpochMs()
        val migratedHistory = HistoryBatchFactory.followRenames(state.historyBatches, renamedUriByOldId)
        val updatedHistory = if (mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
            val newBatch = HistoryBatchFactory.build(
                batchId = nextBatchId(historyNow),
                title = if (selected.size == 1) {
                    selected.first().asset.fileName
                } else {
                    appStrings().saveBatchHistoryTitle(successCount)
                },
                timestampLabel = formatBatchTimestamp(historyNow),
                createdAtEpochMs = historyNow,
                succeededBundles = succeededBundles,
                patchByAssetId = patchByAssetId,
                resultByAssetId = resultByAssetId,
            )
            HistoryRetentionPolicy.prune(listOf(newBatch) + migratedHistory, historyNow)
        } else {
            migratedHistory
        }
        val historyChanged = updatedHistory !== state.historyBatches

        if (cancelled != null || pausedForBackground) {
            val remaining = failedBundles + unprocessedBundles
            // 未写完的照片要冻结原本算出的目标时间：否则重试按缩小后的选区从基准重新编号，
            // 第二张会拿到已写入照片的同一时间（SEQUENTIAL 撞时间）。
            val remainingIds = remaining.map { it.asset.id }.toSet()
            val frozenTargets = if (plan != null && planResult != null) {
                retryTargets.filterKeys { it in remainingIds } +
                    BatchTimePlanner.retryTargetsFor(plan, planResult, remaining.map { it.asset.id })
            } else {
                retryTargets.filterKeys { it in remainingIds }
            }
            val statusMsg = if (cancelled != null) {
                appStrings().saveCancelledStatus(successCount)
            } else {
                appStrings().savePausedForBackgroundStatus(successCount, unprocessedBundles.size)
            }
            // 先把已完成的部分落到状态里，再透传取消或安全暂停，避免「中断一次就丢账」；
            // skipped（本来就没有可写变更）继续留在选区，不该因为一次中断就消失
            state = state.copy(
                selectedBundles = remaining + skipped,
                isProcessing = false,
                batchTimeRetryTargets = frozenTargets,
                historyBatches = updatedHistory,
                statusMessage = statusMsg,
            )
            if (cancelled != null) {
                if (historyChanged) persistHistoryNow(updatedHistory)
                releaseBackgroundSession()
                throw cancelled
            }
            if (historyChanged) persistHistoryNow(updatedHistory)
            releaseBackgroundSession()
            onShowToast(statusMsg)
            drainPendingSharedImport()
            return
        }

        // 只有全部成功才需要重读刷新；部分失败时失败项保持原 bundle、成功项已移出选区，
        // 无需整批 readMetadata（避免多余的磁盘 / iCloud I/O）。
        // 刷新属于可取消的收尾步骤：先记下取消与失败，等「已完成的写入」提交进历史后再透传；
        // 重读失败保留旧值但要计入警告，不能静默（铁律 6）。
        var refreshCancelled: CancellationException? = null
        var refreshFailures = 0
        val refreshed = if (failCount == 0 && mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
            val renamedTargets = selected.map { bundle ->
                bundle.copy(asset = bundle.asset.withRenamedUri(resultByAssetId[bundle.asset.id]?.newAssetId))
            }
            val outcome = refreshBundles(renamedTargets) { asset -> repository.readMetadata(asset) }
            refreshCancelled = outcome.cancelled
            refreshFailures = outcome.failureCount
            // 「相册时间 → 展示时间」的派生属于读取语义，由平台仓储在 readMetadata 里给出
            //（iOS 原地改时间只写 PHAsset.creationDate）；控制器不再补只在本次会话有效的覆盖值
            outcome.bundles
        } else {
            selected
        }
        // 失败项与无变更跳过项保留在选区：下次重试只作用于未成功项，避免重复写已成功的照片。
        val nextSelection = if (failCount > 0) failedBundles + skipped else refreshed

        // 按序递增部分失败时冻结失败项的目标时间，重试不会从 0 重新编号而撞时间。
        val nextRetryTargets = if (failCount > 0) {
            SavePlanner.nextRetryTargets(
                batchTimePlan = plan,
                planResult = planResult,
                retryTargets = retryTargets,
                failedAssetIds = failedBundles.map { it.asset.id },
            )
        } else {
            emptyMap()
        }

        val allWarnings = warnings + listOfNotNull(
            appStrings().refreshFailedWarning(refreshFailures).takeIf { refreshFailures > 0 },
        )
        val resultMsg = appStrings().saveCompletedStatus(successCount, failCount, skipped.size, firstError, allWarnings)

        state = state.copy(
            selectedBundles = nextSelection,
            isProcessing = false,
            batchTimePlan = if (failCount > 0) plan else null,
            batchTimeRetryTargets = nextRetryTargets,
            pendingPatch = if (failCount > 0) basePatch else MetadataPatch(),
            undoStack = emptyList(),
            redoStack = emptyList(),
            historyBatches = updatedHistory,
            statusMessage = resultMsg,
        )
        if (historyChanged) persistHistoryNow(updatedHistory)
        releaseBackgroundSession()
        toastOutcome(
            successCount = successCount,
            failCount = failCount,
            warnings = allWarnings,
            firstError = firstError,
            successToast = { count -> appStrings().saveSuccessToast(count) },
            failedToast = { reason -> appStrings().saveFailedToast(reason) },
        )
        drainPendingSharedImport()
        // 历史与选区已提交，这里才把收尾阶段的取消透传出去
        refreshCancelled?.let { throw it }
    }

    fun clearHistory() {
        if (state.isProcessing || state.historyBatches.isEmpty()) return
        historyClearedByUser = true
        historyPersistenceBlocked = false
        historyNoticePersistent = false
        historyLoadJob?.cancel()
        state = state.copy(historyBatches = emptyList(), historyNotice = null)
        persistHistory(emptyList())
    }

    private fun restoreHistoryNotice(message: String): String =
        state.historyNotice?.takeIf { historyNoticePersistent } ?: message

    fun restoreBatch(requestedBatch: HistoryBatchSummary) {
        val batch = state.historyBatches.firstOrNull { it.batchId == requestedBatch.batchId } ?: return
        if (state.isProcessing || batch.reverted) return
        val pendingSnapshots = batch.pendingRestoreSnapshots
        if (pendingSnapshots.isEmpty()) return
        val blocking = HistoryBatchFactory.blockingNewerBatch(state.historyBatches, batch)
        if (blocking != null) {
            val msg = appStrings().restoreBlockedByNewerBatchStatus(blocking.title)
            state = state.copy(statusMessage = msg, historyNotice = restoreHistoryNotice(msg))
            onShowToast(msg)
            return
        }
        state = state.copy(isProcessing = true, statusMessage = appStrings().restoringHistoryStatus)
        scope.launch {
            try {
                val assets = pendingSnapshots.map { it.asset }
                val granted = repository.requestWritePermission(assets, SaveMode.MODIFY_ORIGINAL)
                if (granted) {
                    // 逐张恢复并即时记录：中途取消、后台时间将尽或未预期异常都不丢已恢复的账（与写入路径一致），
                    // 不能让单张异常中断整批后什么都不记
                    val restoreResults = mutableListOf<SaveResult>()
                    var restoreCancelled: CancellationException? = null
                    var restorePausedForBackground = false
                    val keepAliveSession = backgroundTaskGuard.beginBatchTask(
                        title = appStrings().restoringHistoryStatus,
                        totalCount = pendingSnapshots.size,
                    )
                    activeBackgroundSession = keepAliveSession
                    try {
                        for (snap in pendingSnapshots) {
                            if (restoreCancelled != null) break
                            if (keepAliveSession.isExpiring) {
                                restorePausedForBackground = true
                                break
                            }
                            try {
                                currentCoroutineContext().ensureActive()
                                // 平台一旦开始写回，等待这一张的结果。取消在下一张开始前生效，
                                // 避免 PhotoKit 已提交，但调度器切回时抛取消而丢失成功记录。
                                restoreResults += withContext(NonCancellable) {
                                    repository.restoreSnapshot(
                                        asset = snap.asset,
                                        beforeBundle = snap,
                                        restoreScopes = batch.restoreScopes[snap.asset.id],
                                        touchedRawTags = batch.restoreTags[snap.asset.id],
                                    )
                                }
                            } catch (ce: CancellationException) {
                                restoreCancelled = ce
                            } catch (t: Throwable) {
                                restoreResults += SaveResult(
                                    assetId = snap.asset.id,
                                    success = false,
                                    errorCode = SaveErrorCodes.UNEXPECTED_RESTORE_ERROR,
                                    errorMessage = t.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault,
                                )
                            }
                            keepAliveSession.updateProgress(restoreResults.size, pendingSnapshots.size)
                        }
                    } catch (t: Throwable) {
                        releaseBackgroundSession()
                        throw t
                    }
                    val restoredCount = restoreResults.count { it.success }
                    val failedResults = restoreResults.filterNot { it.success }
                    val unprocessedCount = pendingSnapshots.size - restoreResults.size
                    val allSucceeded = restoredCount == pendingSnapshots.size

                    // 撤销成功后重读仍留在选区里的照片，避免编辑页继续显示已恢复前的旧值；
                    // 重读失败计入警告，取消先记账、状态提交后再透传
                    val restoredIds = restoreResults.filter { it.success }.map { it.assetId }.toSet()
                    var refreshCancelled: CancellationException? = null
                    var refreshFailures = 0
                    val refreshedSelection = if (restoredIds.isEmpty()) {
                        state.selectedBundles
                    } else {
                        val outcome = refreshBundles(
                            bundles = state.selectedBundles,
                            shouldRefresh = { it.asset.id in restoredIds },
                            read = { asset -> repository.readMetadata(asset) },
                        )
                        refreshCancelled = outcome.cancelled
                        refreshFailures = outcome.failureCount
                        outcome.bundles
                    }
                    val restoreWarnings = restoreResults.mapNotNull { it.warningMessage } + listOfNotNull(
                        appStrings().refreshFailedWarning(refreshFailures).takeIf { refreshFailures > 0 },
                    )
                    val anyPartialRestore = restoreResults.any { it.partialRestore }

                    val historyChanged = restoredIds.isNotEmpty() || allSucceeded
                    val nextHistory = if (historyChanged) {
                        state.historyBatches.map {
                            if (it.batchId == batch.batchId) {
                                it.copy(
                                    reverted = allSucceeded,
                                    partiallyReverted = it.partiallyReverted || anyPartialRestore,
                                    restoredAssetIds = it.restoredAssetIds + restoredIds,
                                )
                            } else {
                                it
                            }
                        }
                    } else {
                        state.historyBatches
                    }
                    val statusMsg = when {
                        restorePausedForBackground -> appStrings().restorePausedForBackgroundStatus(
                            restoredCount,
                            unprocessedCount,
                        )
                        !allSucceeded -> appStrings().restorePartialFailedStatus(
                            restoredCount,
                            pendingSnapshots.size,
                            failedResults.firstOrNull()?.errorMessage,
                        )
                        restoreWarnings.isNotEmpty() -> appStrings().restoredBatchWithWarningStatus(
                            batch.title,
                            restoreWarnings.first(),
                        )
                        else -> appStrings().restoredBatchStatus(batch.title)
                    }
                    state = state.copy(
                        selectedBundles = refreshedSelection,
                        isProcessing = false,
                        statusMessage = statusMsg,
                        historyNotice = restoreHistoryNotice(statusMsg),
                        historyBatches = nextHistory,
                    )
                    if (historyChanged) {
                        persistHistoryNow(nextHistory)
                        // 若本次已成功落盘并清除了旧告警，恢复显示撤销结果。
                        if (state.historyNotice == null && state.statusMessage == statusMsg) {
                            state = state.copy(historyNotice = statusMsg)
                        }
                    }
                    // 历史已落盘（或本批没有历史变化）才释放保活，避免 iOS 先挂起再丢记录
                    releaseBackgroundSession()
                    when {
                        restorePausedForBackground -> onShowToast(statusMsg)
                        !allSucceeded -> onShowToast(statusMsg)
                        restoreWarnings.isNotEmpty() -> onShowToast(restoreWarnings.first())
                        historyNoticePersistent -> onShowToast(statusMsg)
                    }
                    // 状态已提交，这里才把记录中的取消透传出去
                    (restoreCancelled ?: refreshCancelled)?.let { throw it }
                } else {
                    val denied = appStrings().restorePermissionDeniedStatus
                    state = state.copy(
                        isProcessing = false, statusMessage = denied, historyNotice = restoreHistoryNotice(denied),
                    )
                    onShowToast(denied)
                }
                currentCoroutineContext().ensureActive()
                drainPendingSharedImport()
            } catch (ce: CancellationException) {
                releaseBackgroundSession()
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                releaseBackgroundSession()
                val reason = throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                val failed = appStrings().restoreFailedStatus(reason)
                // 历史页看不到编辑页状态栏：失败原因写进历史页并弹一次 toast
                state = state.copy(
                    isProcessing = false, statusMessage = failed, historyNotice = restoreHistoryNotice(failed),
                )
                onShowToast(failed)
                drainPendingSharedImport()
            }
        }
    }

    /** 逐张写入：取消、后台时间将尽与未预期异常都即时落成结果记录，保存与克隆两条路径共用。 */
    private suspend fun writeAssets(
        writes: List<Pair<PhotoAssetRef, MetadataPatch>>,
        mode: SaveMode,
        shouldPause: () -> Boolean = { false },
        onItemFinished: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): BatchWriteOutcome = runWriteBatch(
        writes = writes,
        mode = mode,
        fallbackErrorMessage = appStrings().writeFailedDefault,
        shouldPause = shouldPause,
        onItemFinished = onItemFinished,
        apply = { asset, patch, saveMode -> repository.applyMetadataPatch(asset, patch, saveMode) },
    )

    /** 克隆与保存共用的收尾 toast：有警告优先展示第一条，失败给出可解释原因。 */
    private fun toastOutcome(
        successCount: Int,
        failCount: Int,
        warnings: List<String>,
        firstError: String?,
        successToast: (Int) -> String,
        failedToast: (String) -> String,
    ) {
        when {
            failCount == 0 && successCount > 0 -> {
                onShowToast(if (warnings.isNotEmpty()) warnings.first() else successToast(successCount))
            }
            failCount > 0 -> {
                val reason = firstError?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                onShowToast(failedToast(reason))
            }
        }
    }
}
