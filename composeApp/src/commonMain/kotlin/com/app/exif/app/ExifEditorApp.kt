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
import com.app.exif.domain.PlatformExifRepository
import com.app.exif.domain.PlatformGallerySource
import com.app.exif.domain.SaveMode
import com.app.exif.domain.SharedImportEvent
import com.app.exif.domain.usecase.ExifDateTimeUtils
import com.app.exif.domain.usecase.FilenameTimeParser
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
            onDismiss = { state = state.copy(showTimeSheet = false) },
            onApplySingleTime = { dateTime, offset ->
                state = state.copy(
                    pendingPatch = state.pendingPatch.copy(
                        newDateTimeOriginal = dateTime.ifBlank { null },
                        newOffsetTime = offset.ifBlank { null },
                    ),
                )
            },
            onApplyBatchFilenameExtract = {
                val sample = state.primaryBundle?.asset?.fileName.orEmpty()
                val offsetMins = ExifDateTimeUtils.parseOffsetMinutes(
                    state.pendingPatch.newOffsetTime ?: state.primaryBundle?.structured?.offsetTimeOriginal,
                ) ?: 8 * 60
                val parsed = FilenameTimeParser.extractExifDateTimeOrWechat(sample, offsetMins)
                state = state.copy(
                    pendingPatch = state.pendingPatch.copy(newDateTimeOriginal = parsed),
                    statusMessage = if (parsed != null) "已从文件名提取时间：$parsed" else "未能从当前文件名匹配到时间",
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
            canModifyOriginal = state.canModifyAllOriginals,
            selectedMode = state.selectedSaveMode,
            onSelectMode = { mode -> state = state.copy(selectedSaveMode = mode) },
            onConfirmSave = { mode ->
                scope.launch {
                    val bundles = state.selectedBundles
                    val assets = bundles.map { it.asset }
                    state = state.copy(isProcessing = true, statusMessage = "正在保存...")

                    if (mode == SaveMode.MODIFY_ORIGINAL) {
                        val granted = repository.requestWritePermission(assets)
                        if (!granted) {
                            state = state.copy(isProcessing = false, statusMessage = "用户取消了原图修改授权")
                            return@launch
                        }
                    }

                    val results = bundles.map { bundle ->
                        repository.applyMetadataPatch(bundle.asset, state.pendingPatch, mode)
                    }
                    val succeededBundles = bundles.zip(results).filter { it.second.success }.map { it.first }
                    val successCount = succeededBundles.size
                    val failCount = results.size - successCount
                    val firstError = results.firstOrNull { !it.success }?.errorMessage

                    val updatedHistory = if (mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
                        val newBatch = HistoryBatchSummary(
                            batchId = "batch_${state.historyBatches.size + 1}",
                            title = if (bundles.size == 1) bundles.first().asset.fileName else "批量修改 ${successCount} 张照片",
                            timestampLabel = "刚刚",
                            photoCount = successCount,
                            reverted = false,
                            snapshots = succeededBundles,
                        )
                        listOf(newBatch) + state.historyBatches
                    } else {
                        state.historyBatches
                    }

                    val refreshedBundles = if (mode == SaveMode.MODIFY_ORIGINAL && successCount > 0) {
                        bundles.map { bundle ->
                            runCatching { repository.readMetadata(bundle.asset) }.getOrDefault(bundle)
                        }
                    } else {
                        bundles
                    }

                    val resultMsg = buildString {
                        append("完成：成功 $successCount 张，失败 $failCount 张")
                        if (!firstError.isNullOrBlank()) append("（$firstError）")
                    }

                    state = state.copy(
                        selectedBundles = refreshedBundles,
                        isProcessing = false,
                        pendingPatch = if (failCount == 0) MetadataPatch() else state.pendingPatch,
                        lastSaveResults = results,
                        historyBatches = updatedHistory,
                        statusMessage = resultMsg,
                    )
                }
            },
            onDismiss = { state = state.copy(showSaveSheet = false) },
        )
    }
}
