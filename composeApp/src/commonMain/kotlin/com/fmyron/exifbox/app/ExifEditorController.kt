package com.fmyron.exifbox.app

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.ExifClonePlanner
import com.fmyron.exifbox.domain.usecase.SavePlanner
import com.fmyron.exifbox.ui.workbench.DEFAULT_PRIVACY_OPTIONS
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import com.fmyron.exifbox.ui.workbench.WorkbenchUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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

    var showCloneSaveSheet by mutableStateOf(false)
        private set

    private data class PendingSharedImport(
        val assets: List<PhotoAssetRef>,
        val onResetToRoot: () -> Unit,
        val onLoaded: () -> Unit,
    )

    private var appendNextSelection: Boolean = false
    private var galleryPickForClone: Boolean = false
    private var pendingClonePatch: MetadataPatch? = null
    private var batchIdCounter: Long = 0L
    private var pendingSharedImport: PendingSharedImport? = null

    private fun clearCloneState() {
        galleryPickForClone = false
        cloneTargetAssets = emptyList()
        pendingClonePatch = null
        showCloneSaveSheet = false
    }

    private fun drainPendingSharedImport() {
        val pending = pendingSharedImport ?: return
        if (state.isProcessing) return
        pendingSharedImport = null
        pending.onResetToRoot()
        appendNextSelection = false
        clearCloneState()
        loadAssets(pending.assets, append = false, onLoaded = pending.onLoaded)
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
    ) {
        if (assets.isEmpty() || state.isProcessing) return
        state = state.copy(
            isProcessing = true,
            statusMessage = "正在读取 ${assets.size} 张照片元数据...",
        )
        scope.launch {
            var failedCount = 0
            var firstError: String? = null
            val loaded = assets.mapNotNull { asset ->
                try {
                    repository.readMetadata(asset) { progress ->
                        state = state.copy(cloudDownloadProgress = progress)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (throwable: Throwable) {
                    failedCount += 1
                    if (firstError == null) firstError = throwable.message
                    null
                }
            }

            if (loaded.isEmpty()) {
                state = state.copy(
                    isProcessing = false,
                    cloudDownloadProgress = null,
                    statusMessage = buildString {
                        append("读取照片失败")
                        if (failedCount > 0) append("（$failedCount 张）")
                        firstError?.let { append("：$it") }
                    },
                )
                drainPendingSharedImport()
                return@launch
            }

            val effectiveAppend = append && state.selectedBundles.isNotEmpty()
            val merged = if (effectiveAppend) {
                (state.selectedBundles + loaded).distinctBy { it.asset.id }
            } else {
                loaded
            }
            // 部分失败后追加新照片时清空冻结时间与顺序计划，避免重编号与冻结项撞时间
            val hadFrozenRetry = effectiveAppend && state.batchTimeRetryTargets.isNotEmpty()
            state = state.copy(
                selectedBundles = merged,
                pendingPatch = if (effectiveAppend) state.pendingPatch else MetadataPatch(),
                batchTimePlan = if (effectiveAppend && !hadFrozenRetry) state.batchTimePlan else null,
                batchTimeRetryTargets = emptyMap(),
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
                statusMessage = buildString {
                    append(if (effectiveAppend) "已添加 ${loaded.size} 张照片" else "已加载 ${loaded.size} 张照片")
                    if (failedCount > 0) {
                        append("，失败 $failedCount 张")
                        firstError?.let { append("（$it）") }
                    }
                },
            )
            onLoaded()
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
        when {
            pickerMode == PhotoPickerMode.DOCUMENTS && photoPicker != null -> {
                scope.launch {
                    loadAssets(photoPicker.pickDocuments(), append = append, onLoaded = onLoaded)
                }
            }
            pickerMode == PhotoPickerMode.APPLICATION && hasGallerySource -> onOpenGallery()
            pickerMode == PhotoPickerMode.SYSTEM && photoPicker != null -> {
                scope.launch {
                    loadAssets(photoPicker.pickPhotos(), append = append, onLoaded = onLoaded)
                }
            }
            hasGallerySource -> onOpenGallery()
            photoPicker != null -> {
                scope.launch {
                    loadAssets(photoPicker.pickPhotos(), append = append, onLoaded = onLoaded)
                }
            }
        }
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
        onPopGallery()
        loadAssets(assets, append = append, onLoaded = onLoaded)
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
                onShowToast("目标照片不能与当前原照片相同")
            }
            filtered.size < picked.size -> {
                cloneTargetAssets = filtered
                onShowToast("已自动排除与原照片相同的照片")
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
        when {
            pickerMode == PhotoPickerMode.DOCUMENTS && photoPicker != null -> {
                scope.launch {
                    applyCloneTargetSelection(photoPicker.pickDocuments())
                }
            }
            pickerMode == PhotoPickerMode.APPLICATION && hasGallerySource -> {
                galleryPickForClone = true
                onOpenGallery()
            }
            pickerMode == PhotoPickerMode.SYSTEM && photoPicker != null -> {
                scope.launch {
                    applyCloneTargetSelection(photoPicker.pickPhotos())
                }
            }
            hasGallerySource -> {
                galleryPickForClone = true
                onOpenGallery()
            }
            photoPicker != null -> {
                scope.launch {
                    applyCloneTargetSelection(photoPicker.pickPhotos())
                }
            }
        }
    }

    fun canModifyCloneTargets(): Boolean {
        return repository.supportsInPlaceExifEdit &&
            cloneTargetAssets.isNotEmpty() &&
            cloneTargetAssets.all { it.canModifyOriginal }
    }

    fun cloneInPlaceDisableReason(): String? {
        if (!repository.supportsInPlaceExifEdit) return "当前平台暂不支持修改原图"
        if (cloneTargetAssets.any { !it.canModifyOriginal }) {
            return "所选目标照片包含只读或不支持原图写入的格式，请另存为新图"
        }
        return null
    }

    fun requestApplyClone(patch: MetadataPatch, onComplete: () -> Unit) {
        if (state.isProcessing) return
        if (cloneTargetAssets.isEmpty() || !patch.hasWritableChanges()) return
        val sourceAsset = state.primaryBundle?.asset
        if (sourceAsset != null && cloneTargetAssets.any { ExifClonePlanner.isSamePhoto(it, sourceAsset) }) {
            onShowToast("目标照片不能与当前原照片相同")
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
        state = state.copy(isProcessing = true, statusMessage = "正在克隆 EXIF...")
        scope.launch {
            try {
                if (mode == SaveMode.MODIFY_ORIGINAL) {
                    val granted = repository.requestWritePermission(targets)
                    if (!granted) {
                        pendingClonePatch = null
                        state = state.copy(isProcessing = false, statusMessage = "用户取消了原图修改授权")
                        onShowToast("克隆失败，未获得原图修改授权")
                        drainPendingSharedImport()
                        return@launch
                    }
                }

                // 修改原图前先读取目标照片快照，便于在历史页一键撤销克隆
                val beforeSnapshots = if (mode == SaveMode.MODIFY_ORIGINAL) {
                    targets.mapNotNull { asset ->
                        try {
                            asset.id to repository.readMetadata(asset)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            null
                        }
                    }.toMap()
                } else {
                    emptyMap()
                }

                val results = targets.map { asset ->
                    repository.applyMetadataPatch(asset, patch, mode)
                }
                val successCount = results.count { it.success }
                val failCount = results.size - successCount
                val firstError = results.firstOrNull { !it.success }?.errorMessage
                val warnings = results.mapNotNull { it.warningMessage }
                val succeededIds = results.filter { it.success }.map { it.assetId }.toSet()

                val succeededSnapshots = targets.mapNotNull { asset ->
                    if (asset.id in succeededIds) beforeSnapshots[asset.id] else null
                }
                val updatedHistory = if (mode == SaveMode.MODIFY_ORIGINAL && succeededSnapshots.isNotEmpty()) {
                    batchIdCounter += 1L
                    val cloneBatch = HistoryBatchSummary(
                        batchId = "batch_$batchIdCounter",
                        title = if (targets.size == 1) {
                            targets.first().fileName
                        } else {
                            "批量克隆 $successCount 张照片"
                        },
                        timestampLabel = "刚刚",
                        photoCount = succeededSnapshots.size,
                        reverted = false,
                        snapshots = succeededSnapshots,
                        badgeLabel = "克隆",
                    )
                    listOf(cloneBatch) + state.historyBatches
                } else {
                    state.historyBatches
                }

                // 若目标照片恰好也在当前编辑选区中，同步刷新其元数据避免展示旧值
                val refreshedSelection = if (mode == SaveMode.MODIFY_ORIGINAL && succeededIds.isNotEmpty()) {
                    state.selectedBundles.map { bundle ->
                        if (bundle.asset.id !in succeededIds) {
                            bundle
                        } else {
                            try {
                                repository.readMetadata(bundle.asset)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                bundle
                            }
                        }
                    }
                } else {
                    state.selectedBundles
                }

                val resultMsg = buildString {
                    append("克隆完成：成功 $successCount 张，失败 $failCount 张")
                    if (!firstError.isNullOrBlank()) append("（$firstError）")
                    if (warnings.isNotEmpty()) {
                        append("；${warnings.first()}")
                        if (warnings.size > 1) append("（另有 ${warnings.size - 1} 张）")
                    }
                }

                pendingClonePatch = null
                state = state.copy(
                    selectedBundles = refreshedSelection,
                    isProcessing = false,
                    lastSaveResults = results,
                    historyBatches = updatedHistory,
                    statusMessage = resultMsg,
                )
                when {
                    failCount == 0 && successCount > 0 -> {
                        val toastText = when {
                            warnings.isNotEmpty() -> warnings.first()
                            successCount == 1 -> "克隆成功"
                            else -> "克隆成功 $successCount 张"
                        }
                        onShowToast(toastText)
                        onComplete()
                    }
                    failCount > 0 -> {
                        val reason = firstError?.takeIf { it.isNotBlank() } ?: "写入失败"
                        onShowToast("克隆失败，$reason")
                    }
                }
                drainPendingSharedImport()
            } catch (ce: CancellationException) {
                pendingClonePatch = null
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                pendingClonePatch = null
                val reason = throwable.message?.takeIf { it.isNotBlank() } ?: "写入异常"
                state = state.copy(isProcessing = false, statusMessage = "克隆失败：$reason")
                onShowToast("克隆失败，$reason")
                drainPendingSharedImport()
            }
        }
    }

    fun handleSharedImport(
        assets: List<PhotoAssetRef>,
        onResetToRoot: () -> Unit,
        onLoaded: () -> Unit,
    ) {
        if (assets.isEmpty()) return
        if (state.isProcessing) {
            pendingSharedImport = PendingSharedImport(
                assets = assets,
                onResetToRoot = onResetToRoot,
                onLoaded = onLoaded,
            )
            return
        }
        pendingSharedImport = null
        onResetToRoot()
        appendNextSelection = false
        clearCloneState()
        loadAssets(assets, append = false, onLoaded = onLoaded)
    }

    fun discardEditorAndHome(onNavigateHome: () -> Unit) {
        showDiscardDialog = false
        appendNextSelection = false
        clearCloneState()
        state = WorkbenchUiState(historyBatches = state.historyBatches)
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

    fun toggleSyncAllTimes(checked: Boolean) {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(syncAllTimeFields = checked),
            ),
        )
    }

    fun toggleRenameToShootingTime(checked: Boolean) {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(renameToShootingTime = checked),
            ),
        )
    }

    fun applySingleTime(dateTime: String) {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                batchTimePlan = null,
                batchTimeRetryTargets = emptyMap(),
                statusMessage = "已设置统一时间：$dateTime",
                pendingPatch = state.pendingPatch.copy(
                    newDateTimeOriginal = dateTime.ifBlank { null },
                ),
            ),
        )
    }

    fun applyBatchTimePlan(plan: BatchTimePlan) {
        if (state.isProcessing) return
        val preview = BatchTimePlanner.compute(plan, state.selectedBundles)
        state = state.applyEdit(
            state.copy(
                batchTimePlan = plan,
                batchTimeRetryTargets = emptyMap(),
                statusMessage = buildString {
                    append("已应用${plan.previewLabel()}")
                    if (preview.skippedCount > 0) {
                        append("，${preview.skippedCount} 张无法计算时间，仍会应用其他修改")
                    }
                },
                pendingPatch = state.pendingPatch.copy(
                    newDateTimeOriginal = null,
                ),
            ),
        )
    }

    fun applyLocation(lat: Double, lon: Double) {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    clearLocation = false,
                    newLatitudeWgs84 = lat,
                    newLongitudeWgs84 = lon,
                ),
            ),
        )
    }

    fun clearLocation() {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    clearLocation = true,
                    newLatitudeWgs84 = null,
                    newLongitudeWgs84 = null,
                ),
            ),
        )
    }

    fun applyArtist(artist: String) {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    clearArtist = false,
                    newArtist = artist,
                ),
            ),
        )
    }

    fun clearArtist() {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    clearArtist = true,
                    newArtist = null,
                ),
            ),
        )
    }

    fun applySoftware(software: String) {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    clearSoftware = false,
                    newSoftware = software,
                ),
            ),
        )
    }

    fun clearSoftware() {
        if (state.isProcessing) return
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    clearSoftware = true,
                    newSoftware = null,
                ),
            ),
        )
    }

    fun setRawTagOverride(key: String, newValue: String) {
        if (state.isProcessing) return
        val updatedOverrides = state.pendingPatch.rawTagOverrides + (key to newValue)
        val updatedRemovals = state.pendingPatch.rawTagRemovals.filterNot { it == key }
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    rawTagOverrides = updatedOverrides,
                    rawTagRemovals = updatedRemovals,
                ),
            ),
        )
    }

    fun markRawTagRemoval(key: String) {
        if (state.isProcessing) return
        val updatedOverrides = state.pendingPatch.rawTagOverrides - key
        val updatedRemovals = (state.pendingPatch.rawTagRemovals + key).distinct()
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    rawTagOverrides = updatedOverrides,
                    rawTagRemovals = updatedRemovals,
                ),
            ),
        )
    }

    fun revertRawTag(key: String) {
        if (state.isProcessing) return
        val updatedOverrides = state.pendingPatch.rawTagOverrides - key
        val updatedRemovals = state.pendingPatch.rawTagRemovals.filterNot { it == key }
        state = state.applyEdit(
            state.copy(
                pendingPatch = state.pendingPatch.copy(
                    rawTagOverrides = updatedOverrides,
                    rawTagRemovals = updatedRemovals,
                ),
            ),
        )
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
                    privacyPreset = null,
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
                statusMessage = buildString {
                    append("没有可写入的变更")
                    if (skipped.isNotEmpty()) {
                        append("：${skipped.size} 张未匹配到时间且无其他修改")
                    }
                },
            )
            return
        }

        state = state.copy(isProcessing = true, statusMessage = "正在保存...")
        scope.launch {
            if (mode == SaveMode.MODIFY_ORIGINAL) {
                val granted = repository.requestWritePermission(writes.map { it.first.asset })
                if (!granted) {
                    state = state.copy(isProcessing = false, statusMessage = "用户取消了原图修改授权")
                    onShowToast("保存失败，未获得原图修改授权")
                    drainPendingSharedImport()
                    return@launch
                }
            }

            val results = writes.map { (bundle, patch) ->
                repository.applyMetadataPatch(bundle.asset, patch, mode)
            }
            val attempts = writes.zip(results)
            val succeededBundles = attempts.filter { it.second.success }.map { it.first.first }
            val failedBundles = attempts.filterNot { it.second.success }.map { it.first.first }
            val successCount = succeededBundles.size
            val failCount = failedBundles.size
            val firstError = results.firstOrNull { !it.success }?.errorMessage
            val warnings = results.mapNotNull { it.warningMessage }

            val updatedHistory = if (mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
                batchIdCounter += 1L
                val newBatch = HistoryBatchSummary(
                    batchId = "batch_$batchIdCounter",
                    title = if (selected.size == 1) {
                        selected.first().asset.fileName
                    } else {
                        "批量修改 $successCount 张照片"
                    },
                    timestampLabel = "刚刚",
                    photoCount = successCount,
                    reverted = false,
                    snapshots = succeededBundles,
                )
                listOf(newBatch) + state.historyBatches
            } else {
                state.historyBatches
            }

            // 只有全部成功才需要重读刷新；部分失败时失败项保持原 bundle、成功项已移出选区，
            // 无需整批 readMetadata（避免多余的磁盘 / iCloud I/O）。
            val resultByAssetId = results.associateBy { it.assetId }
            val refreshed = if (failCount == 0 && mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
                selected.map { bundle ->
                    val renamedId = resultByAssetId[bundle.asset.id]?.newAssetId
                    val targetAsset = if (!renamedId.isNullOrBlank() && renamedId != bundle.asset.uriOrPath) {
                        bundle.asset.copy(id = renamedId, uriOrPath = renamedId)
                    } else {
                        bundle.asset
                    }
                    try {
                        repository.readMetadata(targetAsset)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        bundle.copy(asset = targetAsset)
                    }
                }
            } else {
                selected
            }
            // 失败项保留在选区：下次重试只作用于它们，避免把已成功的修改重复写一遍。
            val nextSelection = if (failCount > 0) failedBundles else refreshed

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

            val skippedResults = skipped.map {
                SaveResult(
                    assetId = it.asset.id,
                    success = false,
                    errorCode = "SKIPPED",
                    errorMessage = "未匹配到时间且无其他待写入修改",
                )
            }

            val resultMsg = buildString {
                append("完成：成功 $successCount 张，失败 $failCount 张")
                if (skipped.isNotEmpty()) append("，跳过 ${skipped.size} 张")
                if (failCount > 0) append("；失败项已保留在选区，可直接重试")
                if (!firstError.isNullOrBlank()) append("（$firstError）")
                if (warnings.isNotEmpty()) {
                    append("；${warnings.first()}")
                    if (warnings.size > 1) append("（另有 ${warnings.size - 1} 张）")
                }
            }

            state = state.copy(
                selectedBundles = nextSelection,
                isProcessing = false,
                batchTimePlan = if (failCount > 0) plan else null,
                batchTimeRetryTargets = nextRetryTargets,
                pendingPatch = if (failCount > 0) basePatch else MetadataPatch(),
                undoStack = emptyList(),
                redoStack = emptyList(),
                lastSaveResults = results + skippedResults,
                historyBatches = updatedHistory,
                statusMessage = resultMsg,
            )
            when {
                failCount == 0 && successCount > 0 -> {
                    val toastText = when {
                        warnings.isNotEmpty() -> warnings.first()
                        successCount == 1 -> "保存成功"
                        else -> "保存成功 $successCount 张"
                    }
                    onShowToast(toastText)
                }
                failCount > 0 -> {
                    val reason = firstError?.takeIf { it.isNotBlank() } ?: "写入失败"
                    onShowToast("保存失败，$reason")
                }
            }
            drainPendingSharedImport()
        }
    }

    fun restoreBatch(batch: HistoryBatchSummary) {
        if (state.isProcessing || batch.reverted) return
        state = state.copy(isProcessing = true, statusMessage = "正在撤销修改...")
        scope.launch {
            val assets = batch.snapshots.map { it.asset }
            val granted = repository.requestWritePermission(assets)
            if (granted) {
                val restoreResults = batch.snapshots.map { snap ->
                    repository.restoreSnapshot(snap.asset, snap)
                }
                val restoredCount = restoreResults.count { it.success }
                val failedResults = restoreResults.filterNot { it.success }
                val allSucceeded = failedResults.isEmpty()

                state = state.copy(
                    isProcessing = false,
                    statusMessage = if (allSucceeded) {
                        "已撤销批次：${batch.title}"
                    } else {
                        "撤销部分失败（成功 $restoredCount/${batch.snapshots.size}）：${failedResults.firstOrNull()?.errorMessage ?: "写入失败"}"
                    },
                    historyBatches = if (allSucceeded) {
                        state.historyBatches.map {
                            if (it.batchId == batch.batchId) it.copy(reverted = true) else it
                        }
                    } else {
                        state.historyBatches
                    },
                )
            } else {
                state = state.copy(isProcessing = false, statusMessage = "未获得写入权限，撤销已取消")
            }
            drainPendingSharedImport()
        }
    }
}
