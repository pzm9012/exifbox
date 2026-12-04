package com.app.exif.ui.workbench

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.exif.ui.components.PhotoThumbnail
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Privacy
import top.yukonga.miuix.kmp.icon.symbol.WorldClock
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 方案三：单页轻卡片效率流工作台（基于 Miuix）。
 * 结构：顶部紧凑信息条 + 3 张核心卡片（时间 / 位置 / 参数与原始数据）+ 底部悬浮操作栏。
 */
@Composable
fun WorkbenchScreen(
    state: WorkbenchUiState,
    onPickPhotos: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenTimeSheet: () -> Unit,
    onToggleSyncAllTimes: (Boolean) -> Unit,
    onOpenLocationDialog: () -> Unit,
    onClearLocation: () -> Unit,
    onOpenRawTags: () -> Unit,
    onOpenPrivacySheet: () -> Unit,
    onOpenSaveSheet: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            TopAppBar(
                title = "EXIF 工作台",
                largeTitle = "EXIF 工作台",
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(
                        onClick = onPickPhotos,
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Image),
                            contentDescription = "重新选图",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.padding(end = 10.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.WorldClock),
                            contentDescription = "修改历史",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (state.selectedBundles.isNotEmpty()) {
                FloatingBottomActionBar(
                    canSave = state.hasPendingChanges && !state.isProcessing,
                    isProcessing = state.isProcessing,
                    hasPrivacyPending = state.hasPrivacyPending,
                    onOpenPrivacySheet = onOpenPrivacySheet,
                    onOpenSaveSheet = onOpenSaveSheet,
                )
            }
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. 顶部紧凑信息条
            item {
                CompactAssetHeaderCard(
                    state = state,
                    onPickPhotos = onPickPhotos,
                )
            }

            if (state.cloudDownloadProgress != null) {
                item {
                    val progress = state.cloudDownloadProgress.coerceIn(0f, 1f)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(14.dp),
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

            if (state.selectedBundles.isEmpty()) {
                item {
                    EmptySelectionCard(onPickPhotos = onPickPhotos)
                }
            } else {
                // 2. 卡片一：时间与时区
                item {
                    SmallTitle(text = "时间与相册排序")
                    Card(modifier = Modifier.fillMaxWidth()) {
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
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        SwitchPreference(
                            title = "同步全部时间字段与时区",
                            summary = "同时更新拍摄/创建/修改时间及 OffsetTime",
                            checked = state.pendingPatch.syncAllTimeFields,
                            onCheckedChange = onToggleSyncAllTimes,
                        )
                    }
                }

                // 3. 卡片二：位置信息（WGS-84）
                item {
                    SmallTitle(text = "位置信息（WGS-84）")
                    Card(modifier = Modifier.fillMaxWidth()) {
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
                    Card(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = "相机与曝光摘要",
                            summary = state.displayCameraSummary(),
                            onClick = onOpenRawTags,
                        )
                        state.displayCameraDetails()?.let { details ->
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            Text(
                                text = details,
                                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        ArrowPreference(
                            title = "查看与编辑原始数据",
                            summary = "EXIF / TIFF / GPS / XMP 分组列表、搜索与单条改写",
                            onClick = onOpenRawTags,
                        )
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Text(
                        text = msg,
                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun CompactAssetHeaderCard(
    state: WorkbenchUiState,
    onPickPhotos: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                state.selectedBundles.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .squircleClip(12.dp)
                            .background(MiuixTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                            contentDescription = "选择照片",
                            tint = MiuixTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                state.selectedBundles.size == 1 -> {
                    PhotoThumbnail(
                        asset = state.selectedBundles.first().asset,
                        modifier = Modifier
                            .size(48.dp)
                            .squircleClip(12.dp),
                    )
                }

                else -> {
                    val previewAssets = state.selectedBundles.take(3).map { it.asset }
                    Box(modifier = Modifier.size(width = 64.dp, height = 48.dp)) {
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
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val badgeText = buildString {
                    when {
                        state.selectedBundles.isEmpty() -> append("支持应用内选图或从系统相册分享打开")
                        !state.canModifyAllOriginals -> append("含只读/受限格式 · 仅支持存为新图")
                        state.primaryBundle?.asset?.isLiveOrMotionPhoto == true -> append("实况/动态照片 · 改时间定位将无损保留")
                        else -> append(state.primaryBundle?.asset?.mimeType.orEmpty().uppercase())
                    }
                    if (state.hasPrivacyPending) append(" · 待隐私清理")
                }
                Text(
                    text = badgeText,
                    fontSize = 12.sp,
                    color = if (state.hasPrivacyPending) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.selectedBundles.isEmpty()) {
                TextButton(text = "选择", onClick = onPickPhotos)
            }
        }
    }
}

@Composable
private fun EmptySelectionCard(onPickPhotos: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "选择一张或多张照片开始编辑",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "支持可视化改时间/定位、原始 EXIF 编辑、批量偏移、分项隐私清理与原图快照撤销",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Button(
                onClick = onPickPhotos,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "从相册选择照片")
            }
        }
    }
}

@Composable
private fun FloatingBottomActionBar(
    canSave: Boolean,
    isProcessing: Boolean,
    hasPrivacyPending: Boolean,
    onOpenPrivacySheet: () -> Unit,
    onOpenSaveSheet: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onOpenPrivacySheet,
            cornerRadius = 999.dp,
            colors = if (hasPrivacyPending) {
                ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.primaryContainer,
                    contentColor = MiuixTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                ButtonDefaults.buttonColors()
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Privacy),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = if (hasPrivacyPending) "已选清理" else "隐私清理")
        }
        Button(
            onClick = onOpenSaveSheet,
            enabled = canSave,
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier.weight(1.4f),
        ) {
            Text(text = if (isProcessing) "处理中..." else "保存更改")
        }
    }
}
