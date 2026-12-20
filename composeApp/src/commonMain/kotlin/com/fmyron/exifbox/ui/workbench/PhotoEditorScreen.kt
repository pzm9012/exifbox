package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppArrowPreference
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppCardListGroup
import com.fmyron.exifbox.ui.theme.AppDropdownMenuItem
import com.fmyron.exifbox.ui.theme.AppIconButton
import com.fmyron.exifbox.ui.theme.AppLinearProgressIndicator
import com.fmyron.exifbox.ui.theme.AppClearIcon
import com.fmyron.exifbox.ui.theme.AppMoreIcon
import com.fmyron.exifbox.ui.theme.AppRedoIcon
import com.fmyron.exifbox.ui.theme.AppSaveIcon
import com.fmyron.exifbox.ui.theme.AppUndoIcon
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.AppOverlayIconDropdownMenu
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppSmallTitle
import com.fmyron.exifbox.ui.theme.AppSwitchPreference
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.LocalThemeStyle
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    onRequestExportStaticPhoto: () -> Unit = {},
    onOpenSettings: () -> Unit,
) {
    val s = strings()
    val scrollBehavior = rememberAppScrollBehavior(expandable = false)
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

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = "",
                    expandable = false,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                navigationIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (LocalThemeStyle.current.isCoui) 8.dp else 0.dp),
                    ) {
                        BackNavigationIcon(onBack, enabled = !state.isProcessing)
                        AppIconButton(onClick = onUndo, enabled = state.canUndo && !state.isProcessing) {
                            AppUndoIcon(
                                contentDescription = s.undo,
                                tint = if (state.canUndo && !state.isProcessing) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.disabledOnSurface
                                },
                            )
                        }
                        AppIconButton(onClick = onRedo, enabled = state.canRedo && !state.isProcessing) {
                            AppRedoIcon(
                                contentDescription = s.redo,
                                tint = if (state.canRedo && !state.isProcessing) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.disabledOnSurface
                                },
                            )
                        }
                    }
                },
                actions = {
                    AppIconButton(
                        onClick = onOpenPrivacySheet,
                        enabled = !state.isProcessing,
                    ) {
                        AppClearIcon(
                            contentDescription = s.privacyCleanTitle,
                            tint = when {
                                state.isProcessing -> MiuixTheme.colorScheme.disabledOnSurface
                                state.hasPrivacyPending -> MiuixTheme.colorScheme.primary
                                else -> MiuixTheme.colorScheme.onSurface
                            },
                        )
                    }
                    AppOverlayIconDropdownMenu(
                        items = buildList {
                            if (state.primaryBundle != null) {
                                add(AppDropdownMenuItem(text = s.menuCloneExif, onClick = onOpenCloneExif))
                            }
                            add(AppDropdownMenuItem(text = s.menuAddPhotos, onClick = onAddPhotos))
                            if (supportsOpenWithOtherApp && state.primaryBundle != null) {
                                add(AppDropdownMenuItem(text = s.menuOpenWithOtherApp, onClick = onOpenWithOtherApp))
                            }
                            add(AppDropdownMenuItem(text = s.settings, onClick = onOpenSettings))
                        },
                        enabled = !state.isProcessing,
                    ) {
                        AppMoreIcon(
                            contentDescription = s.more,
                            tint = if (!state.isProcessing) {
                                MiuixTheme.colorScheme.onSurface
                            } else {
                                MiuixTheme.colorScheme.disabledOnSurface
                            },
                        )
                    }
                    AppIconButton(
                        onClick = onSave,
                        enabled = state.hasPendingChanges && !state.isProcessing,
                    ) {
                        AppSaveIcon(
                            contentDescription = s.save,
                            tint = if (state.hasPendingChanges && !state.isProcessing) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.disabledOnSurface
                            },
                        )
                    }
                },
                )
            }
        },
    ) { paddingValues ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
        val (contentStart, contentEnd) = responsiveHorizontalContentPadding(paddingValues, maxWidth)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .appOverScrollVertical(scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            overscrollEffect = rememberAppOverscrollEffect(),
            contentPadding = PaddingValues(
                start = contentStart,
                end = contentEnd,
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
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = s.icloudDownloading((progress * 100).toInt()),
                                style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            AppLinearProgressIndicator(
                                progress = progress,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 2. 卡片一：时间与时区
            item {
                AppSmallTitle(text = s.sectionTime)
                AppCardListGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = appCardHorizontalPadding())
                        .padding(bottom = 12.dp),
                ) {
                    item {
                        AppArrowPreference(
                            title = if (state.isBatchMode) s.batchTimeAdjustTitle else s.captureTimeTitle,
                            summary = displayDateTime,
                            onClick = onOpenTimeSheet,
                        )
                    }
                    displayTimeDetails?.let { details ->
                        item {
                            Column {
                                if (!LocalThemeStyle.current.isCoui && !LocalThemeStyle.current.isMaterial) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                                Text(
                                    text = details,
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                    item {
                        AppSwitchPreference(
                            title = s.syncAllTimesTitle,
                            summary = s.syncAllTimesSummary,
                            checked = state.pendingPatch.syncAllTimeFields,
                            onCheckedChange = onToggleSyncAllTimes,
                        )
                    }
                    if (supportsFileRename) {
                        item {
                            // 批量模式只给通用标题：逐张文件名预览要遍历全部照片，不在组合期做重计算
                            val renameFileName = displayRenameFileName
                            AppSwitchPreference(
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
            }

            // 3. 卡片二：位置信息（WGS-84）
            item {
                AppSmallTitle(text = s.sectionLocation)
                AppCardListGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = appCardHorizontalPadding())
                        .padding(bottom = 12.dp),
                ) {
                    item {
                        AppArrowPreference(
                            title = s.gpsCoordsTitle,
                            summary = displayLocation,
                            onClick = onOpenLocationDialog,
                        )
                    }
                    item {
                        AppArrowPreference(
                            title = s.clearLocationTitle,
                            summary = s.clearLocationSummary,
                            onClick = onClearLocation,
                        )
                    }
                }
            }

            // 4. 卡片三：拍摄参数与原始数据切换
            item {
                AppSmallTitle(text = s.sectionCameraAndRaw)
                AppCardListGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = appCardHorizontalPadding())
                        .padding(bottom = 12.dp),
                ) {
                    item {
                        AppArrowPreference(
                            title = s.cameraAndParamsTitle,
                            summary = displayCameraSummary,
                            onClick = onOpenRawTags,
                        )
                    }
                    displayCameraDetails?.let { details ->
                        item {
                            Column {
                                if (!LocalThemeStyle.current.isCoui && !LocalThemeStyle.current.isMaterial) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                                Text(
                                    text = details,
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                    item {
                        AppArrowPreference(
                            title = s.artistTitle,
                            summary = displayArtist,
                            onClick = onOpenArtistDialog,
                        )
                    }
                    item {
                        AppArrowPreference(
                            title = s.softwareTitle,
                            summary = displaySoftware,
                            onClick = onOpenSoftwareDialog,
                        )
                    }
                    item {
                        AppArrowPreference(
                            title = s.rawTagsEntryTitle,
                            summary = "EXIF / TIFF / GPS / XMP",
                            onClick = onOpenRawTags,
                        )
                    }
                }
            }

            // 5. 底部独立操作：仅在选择动态照片时显示
            if (state.canExportStaticPhoto) {
                item {
                    AppSmallTitle(text = s.sectionMotionPhoto)
                    AppCardListGroup(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                    ) {
                        item {
                            AppArrowPreference(
                                title = s.exportStaticPhotoTitle,
                                summary = s.exportStaticPhotoSummary,
                                enabled = !state.isProcessing,
                                onClick = onRequestExportStaticPhoto,
                            )
                        }
                    }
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
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = appCardHorizontalPadding())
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
