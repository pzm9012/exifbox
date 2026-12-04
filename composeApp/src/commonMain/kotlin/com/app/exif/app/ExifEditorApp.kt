package com.app.exif.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.app.exif.domain.MetadataPatch
import com.app.exif.domain.PhotoAssetRef
import com.app.exif.domain.PhotoMetadataBundle
import com.app.exif.domain.PlatformExifRepository
import com.app.exif.domain.PlatformGallerySource
import com.app.exif.domain.SaveMode
import com.app.exif.domain.SaveResult
import com.app.exif.domain.SharedImportEvent
import com.app.exif.domain.usecase.BatchTimePlanner
import com.app.exif.ui.history.HistoryScreen
import com.app.exif.ui.picker.GalleryPickerScreen
import com.app.exif.ui.rawtags.RawTagsScreen
import com.app.exif.ui.sheets.LocationEditDialog
import com.app.exif.ui.sheets.PrivacyCleanBottomSheet
import com.app.exif.ui.sheets.SaveModeBottomSheet
import com.app.exif.ui.sheets.TimeEditBottomSheet
import com.app.exif.ui.workbench.HistoryBatchSummary
import com.app.exif.ui.workbench.PlatformPhotoPicker
import com.app.exif.ui.workbench.WorkbenchScreen
import com.app.exif.ui.workbench.WorkbenchUiState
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
    data object GalleryPicker : EditorRoute

    @Serializable
    data object RawTags : EditorRoute

    @Serializable
    data object History : EditorRoute
}

@Composable
fun ExifEditorApp(
    repository: PlatformExifRepository,
    photoPicker: PlatformPhotoPicker? = null,
    gallerySource: PlatformGallerySource? = null,
    sharedImportEvent: SharedImportEvent? = null,
) {
    val themeController = remember {
        ThemeController(
            colorSchemeMode = ColorSchemeMode.MonetSystem,
            keyColor = Color(0xFF3482FF),
        )
    }

    MiuixTheme(controller = themeController) {
        val scope = rememberCoroutineScope()
        val backStack = rememberNavBackStack<EditorRoute>(EditorRoute.Workbench)
        var state by remember { mutableStateOf(WorkbenchUiState()) }

        fun loadAssets(assets: List<PhotoAssetRef>) {
            if (assets.isEmpty()) return
            scope.launch {
                state = state.copy(isProcessing = true, statusMessage = "正在读取 ${assets.size} 张照片元数据...")
                val loaded = assets.mapNotNull { asset ->
                    runCatching {
                        repository.readMetadata(asset) { progress ->
                            state = state.copy(cloudDownloadProgress = progress)
                        }
                    }.getOrNull()
                }
                state = state.copy(
                    selectedBundles = loaded,
                    pendingPatch = MetadataPatch(),
                    batchTimePlan = null,
                    batchTimeRetryTargets = emptyMap(),
                    isProcessing = false,
                    cloudDownloadProgress = null,
                    statusMessage = "已加载 ${loaded.size} 张照片",
                )
            }
        }

        fun openPhotoPicker() {
            if (gallerySource != null) {
                if (backStack.lastOrNull() != EditorRoute.GalleryPicker) {
                    backStack.add(EditorRoute.GalleryPicker)
                }
            } else if (photoPicker != null) {
                scope.launch {
                    val picked = photoPicker.pickPhotos()
                    loadAssets(picked)
                }
            }
        }

        LaunchedEffect(sharedImportEvent?.eventId) {
            val event = sharedImportEvent ?: return@LaunchedEffect
            if (event.assets.isNotEmpty()) {
                while (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
                loadAssets(event.assets)
            }
        }

        NavDisplay(
            backStack = backStack,
            onBack = {
                if (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
            },
        ) {
            entry<EditorRoute.Workbench> {
                WorkbenchScreen(
                    state = state,
                    onPickPhotos = ::openPhotoPicker,
                    onOpenHistory = {
                        if (backStack.lastOrNull() != EditorRoute.History) {
                            backStack.add(EditorRoute.History)
                        }
                    },
                    onOpenTimeSheet = {
                        state = state.copy(showTimeSheet = true)
                    },
                    onToggleSyncAllTimes = { checked ->
                        state = state.copy(
                            pendingPatch = state.pendingPatch.copy(syncAllTimeFields = checked),
                        )
                    },
                    onOpenLocationDialog = {
                        state = state.copy(showLocationDialog = true)
                    },
                    onClearLocation = {
                        state = state.copy(
                            pendingPatch = state.pendingPatch.copy(
                                clearLocation = true,
                                newLatitudeWgs84 = null,
                                newLongitudeWgs84 = null,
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
                    onOpenSaveSheet = {
                        state = state.copy(showSaveSheet = true)
                    },
                )
            }

            entry<EditorRoute.GalleryPicker> {
                val source = gallerySource
                if (source != null) {
                    GalleryPickerScreen(
                        gallerySource = source,
                        onConfirmSelection = { assets ->
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                            loadAssets(assets)
                        },
                        onBack = {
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
                        state = state.copy(
                            pendingPatch = state.pendingPatch.copy(
                                rawTagOverrides = updatedOverrides,
                                rawTagRemovals = updatedRemovals,
                            ),
                        )
                    },
                    onMarkRemoval = { key ->
                        val updatedOverrides = state.pendingPatch.rawTagOverrides - key
                        val updatedRemovals = (state.pendingPatch.rawTagRemovals + key).distinct()
                        state = state.copy(
                            pendingPatch = state.pendingPatch.copy(
                                rawTagOverrides = updatedOverrides,
                                rawTagRemovals = updatedRemovals,
                            ),
                        )
                    },
                    onRevertTag = { key ->
                        val updatedOverrides = state.pendingPatch.rawTagOverrides - key
                        val updatedRemovals = state.pendingPatch.rawTagRemovals.filterNot { it == key }
                        state = state.copy(
                            pendingPatch = state.pendingPatch.copy(
                                rawTagOverrides = updatedOverrides,
                                rawTagRemovals = updatedRemovals,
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
                state = state.copy(
                    batchTimePlan = null,
                    batchTimeRetryTargets = emptyMap(),
                    statusMessage = "已设置统一时间：$dateTime",
                    pendingPatch = state.pendingPatch.copy(
                        newDateTimeOriginal = dateTime.ifBlank { null },
                        newOffsetTime = offset.ifBlank { null },
                    ),
                )
            },
            onApplyBatchPlan = { plan ->
                val preview = BatchTimePlanner.compute(plan, state.selectedBundles)
                state = state.copy(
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
                state = state.copy(
                    pendingPatch = state.pendingPatch.copy(
                        clearLocation = false,
                        newLatitudeWgs84 = lat,
                        newLongitudeWgs84 = lon,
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
                state = state.copy(
                    pendingPatch = state.pendingPatch.copy(privacyPreset = preset),
                    showSaveSheet = true,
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

                    // 逐张组装：时间未匹配的照片仍应写入定位/隐私/Tag 等其他修改；
                    // 完全没有变更的照片不进入写入队列。
                    val writes = mutableListOf<Pair<PhotoMetadataBundle, MetadataPatch>>()
                    val skipped = mutableListOf<PhotoMetadataBundle>()
                    selected.forEach { bundle ->
                        val plannedTime = retryTargets[bundle.asset.id]
                            ?: planResult?.dateTimes?.get(bundle.asset.id)
                        val patch = plan?.mergeInto(basePatch, plannedTime) ?: basePatch
                        if (patch.hasWritableChanges()) {
                            writes += bundle to patch
                        } else {
                            skipped += bundle
                        }
                    }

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
                    val nextRetryTargets = if (failCount > 0 && plan != null && planResult != null) {
                        if (retryTargets.isNotEmpty()) {
                            retryTargets
                        } else {
                            BatchTimePlanner.retryTargetsFor(
                                plan = plan,
                                result = planResult,
                                failedAssetIds = failedBundles.map { it.asset.id },
                            )
                        }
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
                        lastSaveResults = results + skippedResults,
                        historyBatches = updatedHistory,
                        statusMessage = resultMsg,
                    )
                }
            },
            onDismiss = { state = state.copy(showSaveSheet = false) },
        )
    }
}
