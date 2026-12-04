package com.fmyron.exifbox.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.SavePlanner
import com.fmyron.exifbox.ui.about.AboutScreen
import com.fmyron.exifbox.ui.history.HistoryScreen
import com.fmyron.exifbox.ui.home.HomeScreen
import com.fmyron.exifbox.ui.picker.GalleryPickerScreen
import com.fmyron.exifbox.ui.rawtags.RawTagsScreen
import com.fmyron.exifbox.ui.settings.PhotoPickerOptions
import com.fmyron.exifbox.ui.settings.SettingsScreen
import com.fmyron.exifbox.ui.sheets.DiscardChangesDialog
import com.fmyron.exifbox.ui.sheets.LocationEditDialog
import com.fmyron.exifbox.ui.sheets.PrivacyCleanBottomSheet
import com.fmyron.exifbox.ui.sheets.SaveModeBottomSheet
import com.fmyron.exifbox.ui.sheets.TimeEditBottomSheet
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import com.fmyron.exifbox.ui.workbench.PhotoEditorScreen
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import com.fmyron.exifbox.ui.workbench.WorkbenchUiState
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Serializable
sealed interface EditorRoute : NavKey {
    @Serializable
    data object Workbench : EditorRoute

    @Serializable
    data object PhotoEditor : EditorRoute

    @Serializable
    data object GalleryPicker : EditorRoute

    @Serializable
    data object RawTags : EditorRoute

    @Serializable
    data object History : EditorRoute

    @Serializable
    data object Settings : EditorRoute

    @Serializable
    data object About : EditorRoute
}

@Composable
fun ExifEditorApp(
    repository: PlatformExifRepository,
    photoPicker: PlatformPhotoPicker? = null,
    gallerySource: PlatformGallerySource? = null,
    sharedImportEvent: SharedImportEvent? = null,
    photoPickerOptions: PhotoPickerOptions? = null,
    appVersion: String,
) {
    val themeController = remember {
        // 默认跟随系统深浅色 + 蓝色主题色；动态取色可切换为 ColorSchemeMode.MonetSystem/MonetLight/MonetDark
        ThemeController(
            colorSchemeMode = ColorSchemeMode.System,
            keyColor = Color(0xFF3482FF),
        )
    }

    MiuixTheme(controller = themeController) {
        val scope = rememberCoroutineScope()
        val backStack = rememberNavBackStack<EditorRoute>(EditorRoute.Workbench)
        var state by remember { mutableStateOf(WorkbenchUiState()) }
        var pickerMode by remember(photoPickerOptions?.mode) {
            mutableStateOf(photoPickerOptions?.mode ?: PhotoPickerMode.SYSTEM)
        }
        var appendNextSelection by remember { mutableStateOf(false) }
        var showDiscardDialog by remember { mutableStateOf(false) }

        fun showPhotoEditor() {
            if (backStack.lastOrNull() == EditorRoute.PhotoEditor) return
            showDiscardDialog = false
            while (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
            backStack.add(EditorRoute.PhotoEditor)
        }

        fun loadAssets(assets: List<PhotoAssetRef>, append: Boolean = false) {
            if (assets.isEmpty()) return
            scope.launch {
                state = state.copy(isProcessing = true, statusMessage = "正在读取 ${assets.size} 张照片元数据...")
                var failedCount = 0
                var firstError: String? = null
                val loaded = assets.mapNotNull { asset ->
                    runCatching {
                        repository.readMetadata(asset) { progress ->
                            state = state.copy(cloudDownloadProgress = progress)
                        }
                    }.getOrElse { throwable ->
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
                    return@launch
                }

                val effectiveAppend = append && state.selectedBundles.isNotEmpty()
                val merged = if (effectiveAppend) {
                    (state.selectedBundles + loaded).distinctBy { it.asset.id }
                } else {
                    loaded
                }
                state = state.copy(
                    selectedBundles = merged,
                    pendingPatch = if (effectiveAppend) state.pendingPatch else MetadataPatch(),
                    batchTimePlan = if (effectiveAppend) state.batchTimePlan else null,
                    batchTimeRetryTargets = if (effectiveAppend) state.batchTimeRetryTargets else emptyMap(),
                    undoStack = if (effectiveAppend) state.undoStack else emptyList(),
                    redoStack = if (effectiveAppend) state.redoStack else emptyList(),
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
                showPhotoEditor()
            }
        }

        fun openPhotoPicker(append: Boolean) {
            appendNextSelection = append
            val picker = photoPicker

            fun openGallery() {
                if (backStack.lastOrNull() != EditorRoute.GalleryPicker) {
                    backStack.add(EditorRoute.GalleryPicker)
                }
            }

            when {
                pickerMode == PhotoPickerMode.DOCUMENTS && picker != null -> {
                    scope.launch { loadAssets(picker.pickDocuments(), append = append) }
                }
                pickerMode == PhotoPickerMode.APPLICATION && gallerySource != null -> openGallery()
                pickerMode == PhotoPickerMode.SYSTEM && picker != null -> {
                    scope.launch { loadAssets(picker.pickPhotos(), append = append) }
                }
                gallerySource != null -> openGallery()
                picker != null -> {
                    scope.launch { loadAssets(picker.pickPhotos(), append = append) }
                }
            }
        }

        fun discardEditorAndHome() {
            showDiscardDialog = false
            appendNextSelection = false
            state = WorkbenchUiState(historyBatches = state.historyBatches)
            while (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        }

        fun requestExitEditor() {
            if (state.isProcessing) return
            if (state.hasPendingChanges) {
                showDiscardDialog = true
            } else {
                discardEditorAndHome()
            }
        }

        LaunchedEffect(sharedImportEvent?.eventId) {
            val event = sharedImportEvent ?: return@LaunchedEffect
            if (event.assets.isNotEmpty()) {
                while (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
                appendNextSelection = false
                loadAssets(event.assets)
            }
        }

        NavDisplay(
            backStack = backStack,
            onBack = {
                when {
                    backStack.lastOrNull() == EditorRoute.PhotoEditor -> requestExitEditor()
                    backStack.lastOrNull() == EditorRoute.GalleryPicker -> {
                        appendNextSelection = false
                        if (backStack.size > 1) backStack.removeLastOrNull()
                    }
                    backStack.size > 1 -> backStack.removeLastOrNull()
                }
            },
        ) {
            entry<EditorRoute.Workbench> {
                HomeScreen(
                    onPickPhotos = { openPhotoPicker(append = false) },
                    onOpenHistory = {
                        if (backStack.lastOrNull() != EditorRoute.History) {
                            backStack.add(EditorRoute.History)
                        }
                    },
                    onOpenSettings = {
                        if (backStack.lastOrNull() != EditorRoute.Settings) {
                            backStack.add(EditorRoute.Settings)
                        }
                    },
                )
            }

            entry<EditorRoute.PhotoEditor> {
                PhotoEditorScreen(
                    state = state,
                    onBack = ::requestExitEditor,
                    onUndo = { state = state.undoEdit() },
                    onRedo = { state = state.redoEdit() },
                    onAddPhotos = { openPhotoPicker(append = true) },
                    onSave = { state = state.copy(showSaveSheet = true) },
                    onOpenTimeSheet = {
                        state = state.copy(showTimeSheet = true)
                    },
                    onToggleSyncAllTimes = { checked ->
                        state = state.applyEdit(
                            state.copy(
                                pendingPatch = state.pendingPatch.copy(syncAllTimeFields = checked),
                            ),
                        )
                    },
                    onOpenLocationDialog = {
                        state = state.copy(showLocationDialog = true)
                    },
                    onClearLocation = {
                        state = state.applyEdit(
                            state.copy(
                                pendingPatch = state.pendingPatch.copy(
                                    clearLocation = true,
                                    newLatitudeWgs84 = null,
                                    newLongitudeWgs84 = null,
                                ),
                            ),
                        )
                    },
                    onOpenRawTags = {
                        if (backStack.lastOrNull() != EditorRoute.RawTags) {
                            backStack.add(EditorRoute.RawTags)
                        }
                    },
                    onOpenPrivacySheet = {
                        state = state.copy(showPrivacySheet = true)
                    },
                    onOpenSettings = {
                        if (backStack.lastOrNull() != EditorRoute.Settings) {
                            backStack.add(EditorRoute.Settings)
                        }
                    },
                )
            }

            entry<EditorRoute.GalleryPicker> {
                val source = gallerySource
                if (source != null) {
                    GalleryPickerScreen(
                        gallerySource = source,
                        onConfirmSelection = { assets ->
                            val append = appendNextSelection
                            appendNextSelection = false
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                            loadAssets(assets, append = append)
                        },
                        onBack = {
                            appendNextSelection = false
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        },
                    )
                }
            }

            entry<EditorRoute.RawTags> {
                RawTagsScreen(
                    tags = state.primaryBundle?.rawTags.orEmpty(),
                    overrides = state.pendingPatch.rawTagOverrides,
                    removals = state.pendingPatch.rawTagRemovals.toSet(),
                    onSetOverride = { key, newValue ->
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
                    },
                    onMarkRemoval = { key ->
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
                    },
                    onRevertTag = { key ->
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
                    },
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeLastOrNull()
                        }
                    },
                )
            }

            entry<EditorRoute.History> {
                HistoryScreen(
                    batches = state.historyBatches,
                    onRestoreBatch = { batch ->
                        scope.launch {
                            state = state.copy(isProcessing = true, statusMessage = "正在撤销修改...")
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
                        }
                    },
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeLastOrNull()
                        }
                    },
                )
            }

            entry<EditorRoute.Settings> {
                SettingsScreen(
                    appVersion = appVersion,
                    onOpenAbout = {
                        if (backStack.lastOrNull() != EditorRoute.About) {
                            backStack.add(EditorRoute.About)
                        }
                    },
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeLastOrNull()
                        }
                    },
                    photoPickerMode = photoPickerOptions?.let { pickerMode },
                    onPhotoPickerModeChange = { mode ->
                        pickerMode = mode
                        photoPickerOptions?.onModeChange?.invoke(mode)
                    },
                )
            }

            entry<EditorRoute.About> {
                AboutScreen(
                    appVersion = appVersion,
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeLastOrNull()
                        }
                    },
                )
            }
        }

        TimeEditBottomSheet(
            show = state.showTimeSheet,
            initialDateTime = state.pendingPatch.newDateTimeOriginal
                ?: state.primaryBundle?.structured?.dateTimeOriginal
                ?: "2026:01:01 12:00:00",
            initialOffset = state.pendingPatch.newOffsetTime
                ?: state.primaryBundle?.structured?.offsetTimeOriginal
                ?: "+08:00",
            isBatchMode = state.isBatchMode,
            initialPlan = state.batchTimePlan,
            onDismiss = { state = state.copy(showTimeSheet = false) },
            onApplySingleTime = { dateTime, offset ->
                state = state.applyEdit(
                    state.copy(
                        batchTimePlan = null,
                        batchTimeRetryTargets = emptyMap(),
                        statusMessage = "已设置统一时间：$dateTime",
                        pendingPatch = state.pendingPatch.copy(
                            newDateTimeOriginal = dateTime.ifBlank { null },
                            newOffsetTime = offset.ifBlank { null },
                        ),
                    ),
                )
            },
            onApplyBatchPlan = { plan ->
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
                            newOffsetTime = plan.offsetTime,
                        ),
                    ),
                )
            },
        )

        LocationEditDialog(
            show = state.showLocationDialog,
            initialLatitude = state.pendingPatch.newLatitudeWgs84
                ?: state.primaryBundle?.structured?.latitudeWgs84,
            initialLongitude = state.pendingPatch.newLongitudeWgs84
                ?: state.primaryBundle?.structured?.longitudeWgs84,
            onConfirm = { lat, lon ->
                state = state.applyEdit(
                    state.copy(
                        pendingPatch = state.pendingPatch.copy(
                            clearLocation = false,
                            newLatitudeWgs84 = lat,
                            newLongitudeWgs84 = lon,
                        ),
                    ),
                )
            },
            onDismiss = { state = state.copy(showLocationDialog = false) },
        )

        PrivacyCleanBottomSheet(
            show = state.showPrivacySheet,
            selectedPreset = state.selectedPrivacyPreset,
            onSelectPreset = { preset -> state = state.copy(selectedPrivacyPreset = preset) },
            onConfirmClean = { preset ->
                state = state.applyEdit(
                    state.copy(
                        pendingPatch = state.pendingPatch.copy(privacyPreset = preset),
                        showSaveSheet = true,
                    ),
                )
            },
            onDismiss = { state = state.copy(showPrivacySheet = false) },
        )

        SaveModeBottomSheet(
            show = state.showSaveSheet,
            canModifyOriginal = state.canModifyOriginalForEdit(repository.supportsInPlaceExifEdit),
            disabledReason = state.inPlaceDisableReason(repository.supportsInPlaceExifEdit),
            selectedMode = state.selectedSaveMode,
            onSelectMode = { mode -> state = state.copy(selectedSaveMode = mode) },
            onConfirmSave = { mode ->
                scope.launch {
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
                        return@launch
                    }

                    state = state.copy(isProcessing = true, statusMessage = "正在保存...")

                    if (mode == SaveMode.MODIFY_ORIGINAL) {
                        val granted = repository.requestWritePermission(writes.map { it.first.asset })
                        if (!granted) {
                            state = state.copy(isProcessing = false, statusMessage = "用户取消了原图修改授权")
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

                    val updatedHistory = if (mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
                        val newBatch = HistoryBatchSummary(
                            batchId = "batch_${state.historyBatches.size + 1}",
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
                    val refreshed = if (failCount == 0 && mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
                        selected.map { bundle ->
                            runCatching { repository.readMetadata(bundle.asset) }.getOrDefault(bundle)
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
                }
            },
            onDismiss = { state = state.copy(showSaveSheet = false) },
        )

        DiscardChangesDialog(
            show = showDiscardDialog,
            onCancel = { showDiscardDialog = false },
            onDiscard = { discardEditorAndHome() },
        )
    }
}
