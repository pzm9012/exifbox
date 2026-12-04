package com.fmyron.exifbox.ui.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private const val ALL_FOLDERS_LABEL = "全部照片"

/**
 * Android 端应用内置选择器：直接读取 MediaStore 真实 URI，支持文件夹筛选、部分权限增量授权与多选。
 */
@Composable
fun GalleryPickerScreen(
    gallerySource: PlatformGallerySource,
    onConfirmSelection: (List<PhotoAssetRef>) -> Unit,
    onBack: () -> Unit,
    onPreviewPhoto: (assets: List<PhotoAssetRef>, index: Int) -> Unit = { _, _ -> },
) {
    val scope = rememberCoroutineScope()
    var hasPermission by remember { mutableStateOf(false) }
    var isPartialPermission by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<PhotoAssetRef>>(emptyList()) }
    var selectedAssets by remember { mutableStateOf<List<PhotoAssetRef>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf(ALL_FOLDERS_LABEL) }

    val folders = remember(photos) {
        listOf(ALL_FOLDERS_LABEL) + photos.mapNotNull { it.bucketName }.distinct().sorted()
    }
    val activeFolder = if (selectedFolder in folders) selectedFolder else ALL_FOLDERS_LABEL
    val displayedPhotos = remember(photos, activeFolder) {
        if (activeFolder == ALL_FOLDERS_LABEL) {
            photos
        } else {
            photos.filter { it.bucketName == activeFolder }
        }
    }

    suspend fun reloadPhotos() {
        isLoading = true
        loadError = null
        runCatching {
            val granted = gallerySource.hasReadPermission()
            hasPermission = granted
            isPartialPermission = granted && gallerySource.hasPartialReadPermission()
            photos = if (granted) gallerySource.loadGalleryPhotos() else emptyList()
        }.onFailure { throwable ->
            photos = emptyList()
            isPartialPermission = false
            loadError = throwable.message ?: "相册读取失败"
        }
        isLoading = false
    }

    fun requestMorePermissions() {
        scope.launch {
            gallerySource.requestReadPermission()
            reloadPhotos()
        }
    }

    LaunchedEffect(Unit) {
        isLoading = true
        loadError = null
        try {
            val alreadyGranted = gallerySource.hasReadPermission()
            if (!alreadyGranted) {
                gallerySource.requestReadPermission()
            }
        } catch (_: Throwable) {
            // 后续由 reloadPhotos 统一处理错误展示
        }
        reloadPhotos()
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberTopBarBackdrop()
    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = "选择照片",
                    largeTitle = "选择照片",
                    color = topBarContainerColor(backdrop),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = "返回",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    actions = {
                        if (selectedAssets.isNotEmpty()) {
                            TextButton(
                                text = "清空",
                                onClick = { selectedAssets = emptyList() },
                            )
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (hasPermission && photos.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiuixTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (selectedAssets.isEmpty()) "" else "已选 ${selectedAssets.size} 张",
                        style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { onConfirmSelection(selectedAssets) },
                        enabled = selectedAssets.isNotEmpty(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text(text = "确认选择 (${selectedAssets.size})")
                    }
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop)
                .then(
                    if (isLoading || !hasPermission || loadError != null || photos.isEmpty()) {
                        Modifier
                            .padding(paddingValues)
                            .navigationBarsPadding()
                    } else {
                        Modifier
                    },
                ),
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        InfiniteProgressIndicator()
                        Text(
                            text = "正在加载相册...",
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                !hasPermission -> {
                    PermissionPromptCard(
                        title = "未授予照片和视频权限",
                        summary = "拒绝授权后无法读取相册，可点击按钮重新授权",
                        onRequestMore = { requestMorePermissions() },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp)
                            .padding(top = 8.dp),
                    )
                }

                loadError != null -> {
                    Card(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 12.dp)
                            .fillMaxWidth(),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "相册读取失败",
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = loadError ?: "未知错误",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Button(
                                onClick = { scope.launch { reloadPhotos() } },
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = "重试")
                            }
                        }
                    }
                }

                photos.isEmpty() -> {
                    if (isPartialPermission) {
                        PermissionPromptCard(
                            title = "仅允许访问部分照片",
                            summary = "当前未包含可访问的图片，可点击按钮补充授权",
                            onRequestMore = { requestMorePermissions() },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 12.dp)
                                .padding(top = 8.dp),
                        )
                    } else {
                        Card(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 12.dp)
                                .fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = "相册中暂未找到图片文件",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxSize()
                            .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        overscrollEffect = null,
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = paddingValues.calculateTopPadding() + 8.dp,
                            bottom = paddingValues.calculateBottomPadding() + 8.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item(key = "folder_filter", span = { GridItemSpan(maxLineSpan) }) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                            ) {
                                OverlayDropdownPreference(
                                    items = folders,
                                    selectedIndex = folders.indexOf(activeFolder).coerceAtLeast(0),
                                    title = "相册文件夹",
                                    showValue = true,
                                    onSelectedIndexChange = { index ->
                                        selectedFolder = folders[index]
                                    },
                                )
                            }
                        }

                        if (isPartialPermission) {
                            item(key = "partial_permission_banner", span = { GridItemSpan(maxLineSpan) }) {
                                PermissionPromptCard(
                                    title = "仅允许访问部分照片",
                                    summary = null,
                                    onRequestMore = { requestMorePermissions() },
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                        }

                        items(displayedPhotos, key = { it.id }) { asset ->
                            val selectionIndex = selectedAssets.indexOfFirst { it.id == asset.id }
                            val isSelected = selectionIndex >= 0
                            val previewIndex = displayedPhotos.indexOfFirst { it.id == asset.id }.coerceAtLeast(0)
                            GalleryGridTile(
                                asset = asset,
                                selectionOrder = if (isSelected) selectionIndex + 1 else null,
                                onToggleSelect = {
                                    selectedAssets = if (isSelected) {
                                        selectedAssets.filterNot { it.id == asset.id }
                                    } else {
                                        selectedAssets + asset
                                    }
                                },
                                onPreview = {
                                    onPreviewPhoto(displayedPhotos, previewIndex)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionPromptCard(
    title: String,
    summary: String?,
    onRequestMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            TextButton(
                text = "添加更多照片",
                onClick = onRequestMore,
                textStyle = MiuixTheme.textStyles.footnote1,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                minHeight = 32.dp,
            )
        }
    }
}

@Composable
private fun GalleryGridTile(
    asset: PhotoAssetRef,
    selectionOrder: Int?,
    onToggleSelect: () -> Unit,
    onPreview: () -> Unit,
) {
    val isSelected = selectionOrder != null
    val extBadge = asset.fileName.substringAfterLast('.', "").uppercase()
        .takeIf { it in setOf("HEIC", "HEIF", "DNG", "ARW", "CR2", "CR3", "NEF", "PNG", "WEBP") }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .squircleClip(10.dp)
            .then(
                if (isSelected) {
                    Modifier.squircleBorder(
                        width = 2.5.dp,
                        color = MiuixTheme.colorScheme.primary,
                        cornerRadius = 10.dp,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onPreview),
    ) {
        PhotoThumbnail(
            asset = asset,
            modifier = Modifier.fillMaxSize(),
        )

        if (extBadge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = extBadge,
                    fontSize = 10.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(40.dp)
                .clickable(onClick = onToggleSelect)
                .padding(6.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MiuixTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.35f),
                    )
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selectionOrder != null) {
                    Text(
                        text = selectionOrder.toString(),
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
}
