package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.fmyron.exifbox.domain.PhotoAssetRef
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 缩略图（网格/卡片）解码上限（边长）；兼顾平板/高 DPI 网格清晰度与内存开销。 */
private const val THUMB_MAX_PIXEL_SIZE = 384

@Composable
actual fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier,
    contentScale: ContentScale,
    highResolution: Boolean,
    onImageSizeLoaded: ((IntSize) -> Unit)?,
) {
    var showPlaceholder by remember(asset.uriOrPath) { mutableStateOf(false) }
    val bgColor = if (highResolution) Color.Transparent else MiuixTheme.colorScheme.secondaryContainer
    val platformContext = LocalPlatformContext.current
    // 全屏查看按 2048 边长解码，网格与缩略图条显式限定 384 边长以兼顾大屏清晰度与解码开销
    val model = remember(asset.uriOrPath, highResolution, platformContext) {
        val maxSide = if (highResolution) VIEWER_MAX_PIXEL_SIZE else THUMB_MAX_PIXEL_SIZE
        ImageRequest.Builder(platformContext)
            .data(asset.uriOrPath)
            .size(maxSide, maxSide)
            .build()
    }
    Box(
        modifier = modifier.background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = model,
            contentDescription = asset.fileName,
            contentScale = contentScale,
            onLoading = { showPlaceholder = false },
            onSuccess = { state ->
                showPlaceholder = false
                if (onImageSizeLoaded != null) {
                    val intrinsic = state.painter.intrinsicSize
                    if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                        onImageSizeLoaded(IntSize(intrinsic.width.toInt(), intrinsic.height.toInt()))
                    }
                }
            },
            onError = { showPlaceholder = true },
            modifier = Modifier.fillMaxSize(),
        )
        if (showPlaceholder) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Image),
                contentDescription = asset.fileName,
                tint = MiuixTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
