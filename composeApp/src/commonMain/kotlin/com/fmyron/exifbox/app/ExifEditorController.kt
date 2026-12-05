package com.fmyron.exifbox.app

import com.fmyron.exifbox.i18n.appStrings
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.BatchTimePlanResult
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

    var cloneSelectedItemIds by mutableStateOf<Set<String>?>(null)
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
            statusMessage = appStrings().loadingPhotosStatus(assets.size),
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
                    state = state.copy(isProcessing = false, cloudDownloadProgress = null)
                    throw ce
                } catch (throwable: Throwable) {
                    failedCount += 1
                    if (firstError == null) firstError = throwable.message
                    null
                }
            }

            if (loaded.isEmpty()) {
                val failMsg = appStrings().loadPhotosFailedStatus(failedCount, firstError)
                state = state.copy(
                    isProcessing = false,
                    cloudDownloadProgress = null,
                    statusMessage = failMsg,
                )
                onShowToast(failMsg)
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
                statusMessage = appStrings().loadedPhotosStatus(effectiveAppend, loaded.size, failedCount, firstError),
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
        if (assets.isEmpty()) {
            onPopGallery()
            return
        }
        // 等元数据读取完成并提交最终 state 后再执行单次页面切换，
        // 避免先 pop 回首页再中途打断动画推入编辑页造成双动画掉帧。
        loadAssets(assets, append = append) {
            if (append) {
                onPopGallery()
            } else {
                onLoaded()
            }
        }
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

    fun canModifyCloneTargets(patch: MetadataPatch? = pendingClonePatch): Boolean {
        if (cloneTargetAssets.isEmpty() || !cloneTargetAssets.all { it.canModifyOriginal }) return false
        if (repository.supportsInPlaceExifEdit) return true
        return patch != null && patch.isTimeOrLocationOnly()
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
                if (mode == SaveMode.MODIFY_ORIGINAL) {
                    val granted = repository.requestWritePermission(targets)
                    if (!granted) {
                        pendingClonePatch = null
                        state = state.copy(isProcessing = false, statusMessage = appStrings().userCancelledWritePermissionStatus)
                        onShowToast(appStrings().clonePermissionDeniedToast)
                        drainPendingSharedImport()
                        return@launch
                    }
                }

                // 修改原图前先读取目标照片快照；快照读取失败的目标跳过写入，避免改写原图后无法撤销
                val beforeSnapshots = mutableMapOf<String, com.fmyron.exifbox.domain.PhotoMetadataBundle>()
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

                val results = targets.map { asset ->
                    val snapErr = snapshotFailures[asset.id]
                    if (snapErr != null) {
                        SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = "SNAPSHOT_READ_FAILED",
                            errorMessage = snapErr,
                        )
                    } else {
                        repository.applyMetadataPatch(asset, patch, mode)
                    }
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
                        title = if (succeededSnapshots.size == 1) {
                            succeededSnapshots.first().asset.fileName
                        } else {
                            appStrings().cloneBatchHistoryTitle(succeededSnapshots.size)
                        },
                        timestampLabel = appStrings().justNow,
                        photoCount = succeededSnapshots.size,
                        reverted = false,
                        snapshots = succeededSnapshots,
                        badgeLabel = appStrings().cloneBadgeLabel,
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

                val resultMsg = appStrings().cloneCompletedStatus(successCount, failCount, firstError, warnings)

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
                            else -> appStrings().cloneSuccessToast(successCount)
                        }
                        onShowToast(toastText)
                        onComplete()
                    }
                    failCount > 0 -> {
                        val reason = firstError?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                        onShowToast(appStrings().cloneFailedToast(reason))
                    }
                }
                drainPendingSharedImport()
            } catch (ce: CancellationException) {
                pendingClonePatch = null
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                pendingClonePatch = null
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
                statusMessage = appStrings().setUniformTimeStatus(dateTime),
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
                statusMessage = appStrings().appliedBatchPlanStatus(plan.previewLabel(), preview.skippedCount),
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
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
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
        if (mode == SaveMode.MODIFY_ORIGINAL) {
            val granted = repository.requestWritePermission(writes.map { it.first.asset })
            if (!granted) {
                state = state.copy(isProcessing = false, statusMessage = appStrings().userCancelledWritePermissionStatus)
                onShowToast(appStrings().savePermissionDeniedToast)
                drainPendingSharedImport()
                return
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
                    appStrings().saveBatchHistoryTitle(successCount)
                },
                timestampLabel = appStrings().justNow,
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
                errorMessage = appStrings().skippedNoTimeError,
            )
        }

        val resultMsg = appStrings().saveCompletedStatus(successCount, failCount, skipped.size, firstError, warnings)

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
                    else -> appStrings().saveSuccessToast(successCount)
                }
                onShowToast(toastText)
            }
            failCount > 0 -> {
                val reason = firstError?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                onShowToast(appStrings().saveFailedToast(reason))
            }
        }
        drainPendingSharedImport()
    }

    fun restoreBatch(batch: HistoryBatchSummary) {
        if (state.isProcessing || batch.reverted) return
        state = state.copy(isProcessing = true, statusMessage = appStrings().restoringHistoryStatus)
        scope.launch {
            try {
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
                            appStrings().restoredBatchStatus(batch.title)
                        } else {
                            appStrings().restorePartialFailedStatus(restoredCount, batch.snapshots.size, failedResults.firstOrNull()?.errorMessage)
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
                    state = state.copy(isProcessing = false, statusMessage = appStrings().restorePermissionDeniedStatus)
                }
                drainPendingSharedImport()
            } catch (ce: CancellationException) {
                state = state.copy(isProcessing = false)
                throw ce
            } catch (throwable: Throwable) {
                val reason = throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                state = state.copy(isProcessing = false, statusMessage = appStrings().restoreFailedStatus(reason))
                drainPendingSharedImport()
            }
        }
    }
}
