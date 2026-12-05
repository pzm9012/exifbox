package com.fmyron.exifbox.ui.workbench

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import top.yukonga.miuix.kmp.icon.symbol.Back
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
    val backdrop = rememberTopBarBackdrop()

    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = "",
                    expandable = false,
                    color = topBarContainerColor(backdrop),
                navigationIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            enabled = !state.isProcessing,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = "返回",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = onUndo, enabled = state.canUndo && !state.isProcessing) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                                contentDescription = "撤销",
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
                                contentDescription = "恢复",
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
                    OverlayIconDropdownMenu(
                        entry = DropdownEntry(
                            items = buildList {
                                if (state.primaryBundle != null) {
                                    add(DropdownItem(text = "克隆 EXIF", onClick = onOpenCloneExif))
                                }
                                add(DropdownItem(text = "添加照片", onClick = onAddPhotos))
                                if (supportsOpenWithOtherApp && state.primaryBundle != null) {
                                    add(DropdownItem(text = "用其他应用打开", onClick = onOpenWithOtherApp))
                                }
                                add(DropdownItem(text = "设置", onClick = onOpenSettings))
                            },
                        ),
                        enabled = !state.isProcessing,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                            contentDescription = "更多",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onSave,
                        enabled = state.hasPendingChanges && !state.isProcessing,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Save),
                            contentDescription = "保存",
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
                                text = "正在从 iCloud 下载原图 (${(progress * 100).toInt()}%)",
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
                SmallTitle(text = "时间")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = if (state.isBatchMode) "批量时间调整" else "拍摄时间",
                        summary = state.displayDateTime(),
                        onClick = onOpenTimeSheet,
                    )
                    state.displayTimeDetails()?.let { details ->
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Text(
                            text = details,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    SwitchPreference(
                        title = "同步全部时间信息",
                        summary = "同时更新拍摄、数字化与修改时间",
                        checked = state.pendingPatch.syncAllTimeFields,
                        onCheckedChange = onToggleSyncAllTimes,
                    )
                    if (supportsFileRename) {
                        // 批量模式只给通用标题：逐张文件名预览要遍历全部照片，不在组合期做重计算
                        val renameFileName = if (state.isBatchMode) null else state.displayRenameFileName()
                        SwitchPreference(
                            title = if (!state.isBatchMode && renameFileName != null) {
                                "重命名文件为$renameFileName"
                            } else {
                                "按拍摄时间重命名文件"
                            },
                            summary = when {
                                state.isBatchMode ->
                                    "按每张照片的拍摄时间重命名为 IMG_YYYYMMDD_HHMMSS 格式，无法解析时间的照片会跳过"
                                renameFileName == null -> "当前照片无拍摄时间，请先设置拍摄时间"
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
                SmallTitle(text = "位置信息")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = "地理坐标",
                        summary = state.displayLocation(),
                        onClick = onOpenLocationDialog,
                    )
                    ArrowPreference(
                        title = "清除位置信息",
                        summary = "仅抹除 GPS 经纬度与定位时间戳",
                        onClick = onClearLocation,
                    )
                }
            }

            // 4. 卡片三：拍摄参数与原始数据切换
            item {
                SmallTitle(text = "拍摄参数与原始数据")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = "相机与拍摄参数",
                        summary = state.displayCameraSummary(),
                        onClick = onOpenRawTags,
                    )
                    state.displayCameraDetails()?.let { details ->
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Text(
                            text = details,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    ArrowPreference(
                        title = "作者",
                        summary = state.displayArtist(),
                        onClick = onOpenArtistDialog,
                    )
                    ArrowPreference(
                        title = "软件",
                        summary = state.displaySoftware(),
                        onClick = onOpenSoftwareDialog,
                    )
                    ArrowPreference(
                        title = "查看与编辑原始数据",
                        summary = "EXIF / TIFF / GPS / XMP 分组列表、搜索与单条改写",
                        onClick = onOpenRawTags,
                    )
                }
            }

            // 5. 卡片四：隐私清理
            item {
                SmallTitle(text = "隐私清理")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = "隐私清理",
                        summary = state.privacyPresetLabel()?.let { "已选择：$it" }
                            ?: "分项清除位置、设备、时间等元数据",
                        onClick = onOpenPrivacySheet,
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
