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
import com.fmyron.exifbox.ui.components.PhotoThumbnail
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
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Android 端自建 Miuix 相册网格选图页：直接读取 MediaStore 真实 URI，支持多选并保留真实原图写回能力。
 */
@Composable
fun GalleryPickerScreen(
    gallerySource: PlatformGallerySource,
    onConfirmSelection: (List<PhotoAssetRef>) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var hasPermission by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<PhotoAssetRef>>(emptyList()) }
    var selectedAssets by remember { mutableStateOf<List<PhotoAssetRef>>(emptyList()) }

    suspend fun reloadPhotos() {
        isLoading = true
        loadError = null
        runCatching {
            val granted = gallerySource.hasReadPermission()
            hasPermission = granted
            photos = if (granted) gallerySource.loadGalleryPhotos() else emptyList()
        }.onFailure { throwable ->
            photos = emptyList()
            loadError = throwable.message ?: "相册读取失败"
        }
        isLoading = false
    }

    LaunchedEffect(Unit) {
        reloadPhotos()
    }

    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            TopAppBar(
                title = "选择照片",
                largeTitle = "选择照片",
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
                        text = if (selectedAssets.isEmpty()) "点击照片可多选" else "已选 ${selectedAssets.size} 张",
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
                                text = "需要读取相册权限",
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "为获取真实可写的 MediaStore 原图 URI 并读取 GPS 定位信息，请授予照片读取与媒体位置权限。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        val granted = gallerySource.requestReadPermission()
                                        hasPermission = granted
                                        if (granted) {
                                            reloadPhotos()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = "授予相册权限")
                            }
                        }
                    }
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

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = paddingValues.calculateTopPadding() + 8.dp,
                            bottom = paddingValues.calculateBottomPadding() + 8.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(photos, key = { it.id }) { asset ->
                            val selectionIndex = selectedAssets.indexOfFirst { it.id == asset.id }
                            val isSelected = selectionIndex >= 0
                            GalleryGridTile(
                                asset = asset,
                                selectionOrder = if (isSelected) selectionIndex + 1 else null,
                                onClick = {
                                    selectedAssets = if (isSelected) {
                                        selectedAssets.filterNot { it.id == asset.id }
                                    } else {
                                        selectedAssets + asset
                                    }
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
private fun GalleryGridTile(
    asset: PhotoAssetRef,
    selectionOrder: Int?,
    onClick: () -> Unit,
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
            .clickable(onClick = onClick),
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
                .padding(6.dp)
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
