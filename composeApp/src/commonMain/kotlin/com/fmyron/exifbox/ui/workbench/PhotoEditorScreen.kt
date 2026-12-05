package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Redo
import top.yukonga.miuix.kmp.icon.symbol.Save
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

/**
 * 照片编辑二级页：左侧返回/撤销/恢复，右侧添加照片/设置菜单与保存。
 */
@Composable
fun PhotoEditorScreen(
    state: WorkbenchUiState,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onAddPhotos: () -> Unit,
    onSave: () -> Unit,
    onOpenTimeSheet: () -> Unit,
    onToggleSyncAllTimes: (Boolean) -> Unit,
    supportsFileRename: Boolean = true,
    supportsOpenWithOtherApp: Boolean = false,
    onToggleRenameToShootingTime: (Boolean) -> Unit,
    onOpenLocationDialog: () -> Unit,
    onClearLocation: () -> Unit,
    onOpenArtistDialog: () -> Unit,
    onOpenSoftwareDialog: () -> Unit,
    onOpenRawTags: () -> Unit,
    onOpenPrivacySheet: () -> Unit,
    onOpenPhotoViewer: () -> Unit,
    onOpenCloneExif: () -> Unit,
    onOpenWithOtherApp: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val s = strings()
    val backdrop = rememberTopBarBackdrop()
    val displayDateTime = remember(state.selectedBundles, state.pendingPatch, state.batchTimePlan, s) {
        state.displayDateTime()
    }
    val displayTimeDetails = remember(state.selectedBundles, state.pendingPatch, s) {
        state.displayTimeDetails()
    }
    val displayRenameFileName = remember(state.selectedBundles, state.pendingPatch, state.batchTimePlan, state.isBatchMode) {
        if (state.isBatchMode) null else state.displayRenameFileName()
    }
    val displayLocation = remember(state.selectedBundles, state.pendingPatch, s) {
        state.displayLocation()
    }
    val displayCameraSummary = remember(state.selectedBundles, s) {
        state.displayCameraSummary()
    }
    val displayCameraDetails = remember(state.selectedBundles, s) {
        state.displayCameraDetails()
    }
    val displayArtist = remember(state.selectedBundles, state.pendingPatch, s) {
        state.displayArtist()
    }
    val displaySoftware = remember(state.selectedBundles, state.pendingPatch, s) {
        state.displaySoftware()
    }

    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = "",
                    expandable = false,
                    color = topBarContainerColor(backdrop),
                navigationIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackNavigationIcon(onBack, enabled = !state.isProcessing)
                        IconButton(onClick = onUndo, enabled = state.canUndo && !state.isProcessing) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                                contentDescription = s.undo,
                                tint = if (state.canUndo && !state.isProcessing) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                        IconButton(onClick = onRedo, enabled = state.canRedo && !state.isProcessing) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Redo),
                                contentDescription = s.redo,
                                tint = if (state.canRedo && !state.isProcessing) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenPrivacySheet,
                        enabled = !state.isProcessing,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                            contentDescription = s.privacyCleanTitle,
                            tint = if (state.hasPrivacyPending && !state.isProcessing) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                    }
                    OverlayIconDropdownMenu(
                        entry = DropdownEntry(
                            items = buildList {
                                if (state.primaryBundle != null) {
                                    add(DropdownItem(text = s.menuCloneExif, onClick = onOpenCloneExif))
                                }
                                add(DropdownItem(text = s.menuAddPhotos, onClick = onAddPhotos))
                                if (supportsOpenWithOtherApp && state.primaryBundle != null) {
                                    add(DropdownItem(text = s.menuOpenWithOtherApp, onClick = onOpenWithOtherApp))
                                }
                                add(DropdownItem(text = s.settings, onClick = onOpenSettings))
                            },
                        ),
                        enabled = !state.isProcessing,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                            contentDescription = s.more,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onSave,
                        enabled = state.hasPendingChanges && !state.isProcessing,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Save),
                            contentDescription = s.save,
                            tint = if (state.hasPendingChanges && !state.isProcessing) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                },
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .overScrollVertical(),
            overscrollEffect = null,
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 8.dp,
            ),
        ) {
            // 1. 顶部紧凑信息条（仅选中照片后显示，空态只保留一个选择入口）
            if (state.selectedBundles.isNotEmpty()) {
                item {
                    CompactAssetHeaderCard(
                        state = state,
                        onThumbnailClick = onOpenPhotoViewer,
                    )
                }
            }

            if (state.cloudDownloadProgress != null) {
                item {
                    val progress = state.cloudDownloadProgress.coerceIn(0f, 1f)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = s.icloudDownloading((progress * 100).toInt()),
                                style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 2. 卡片一：时间与时区
            item {
                SmallTitle(text = s.sectionTime)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = if (state.isBatchMode) s.batchTimeAdjustTitle else s.captureTimeTitle,
                        summary = displayDateTime,
                        onClick = onOpenTimeSheet,
                    )
                    displayTimeDetails?.let { details ->
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Text(
                            text = details,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    SwitchPreference(
                        title = s.syncAllTimesTitle,
                        summary = s.syncAllTimesSummary,
                        checked = state.pendingPatch.syncAllTimeFields,
                        onCheckedChange = onToggleSyncAllTimes,
                    )
                    if (supportsFileRename) {
                        // 批量模式只给通用标题：逐张文件名预览要遍历全部照片，不在组合期做重计算
                        val renameFileName = displayRenameFileName
                        SwitchPreference(
                            title = if (!state.isBatchMode && renameFileName != null) {
                                s.renameFileTo(renameFileName)
                            } else {
                                s.renameFileByTimeTitle
                            },
                            summary = when {
                                state.isBatchMode ->
                                    s.renameFileBatchSummary
                                renameFileName == null -> s.renameFileNoTimeSummary
                                else -> null
                            },
                            enabled = renameFileName != null || state.isBatchMode,
                            checked = state.pendingPatch.renameToShootingTime,
                            onCheckedChange = onToggleRenameToShootingTime,
                        )
                    }
                }
            }

            // 3. 卡片二：位置信息（WGS-84）
            item {
                SmallTitle(text = s.sectionLocation)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = s.gpsCoordsTitle,
                        summary = displayLocation,
                        onClick = onOpenLocationDialog,
                    )
                    ArrowPreference(
                        title = s.clearLocationTitle,
                        summary = s.clearLocationSummary,
                        onClick = onClearLocation,
                    )
                }
            }

            // 4. 卡片三：拍摄参数与原始数据切换
            item {
                SmallTitle(text = s.sectionCameraAndRaw)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = s.cameraAndParamsTitle,
                        summary = displayCameraSummary,
                        onClick = onOpenRawTags,
                    )
                    displayCameraDetails?.let { details ->
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Text(
                            text = details,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    ArrowPreference(
                        title = s.artistTitle,
                        summary = displayArtist,
                        onClick = onOpenArtistDialog,
                    )
                    ArrowPreference(
                        title = s.softwareTitle,
                        summary = displaySoftware,
                        onClick = onOpenSoftwareDialog,
                    )
                    ArrowPreference(
                        title = s.rawTagsEntryTitle,
                        summary = "EXIF / TIFF / GPS / XMP",
                        onClick = onOpenRawTags,
                    )
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Text(
                        text = msg,
                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun CompactAssetHeaderCard(
    state: WorkbenchUiState,
    onThumbnailClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                state.selectedBundles.size == 1 -> {
                    PhotoThumbnail(
                        asset = state.selectedBundles.first().asset,
                        modifier = Modifier
                            .size(48.dp)
                            .squircleClip(12.dp)
                            .clickable(onClick = onThumbnailClick),
                    )
                }

                else -> {
                    val previewAssets = state.selectedBundles.take(3).map { it.asset }
                    Box(
                        modifier = Modifier
                            .size(width = 64.dp, height = 48.dp)
                            .clickable(onClick = onThumbnailClick),
                    ) {
                        previewAssets.forEachIndexed { index, asset ->
                            PhotoThumbnail(
                                asset = asset,
                                modifier = Modifier
                                    .offset(x = (index * 8).dp)
                                    .size(46.dp)
                                    .squircleClip(10.dp)
                                    .squircleBorder(
                                        width = 1.5.dp,
                                        color = MiuixTheme.colorScheme.surface,
                                        cornerRadius = 10.dp,
                                    ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "${state.selectedBundles.size}",
                                style = MiuixTheme.textStyles.footnote2.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = MiuixTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = state.summaryTitle(),
                    style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = state.displayHeaderSpecs(),
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = if (state.hasPrivacyPending) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
