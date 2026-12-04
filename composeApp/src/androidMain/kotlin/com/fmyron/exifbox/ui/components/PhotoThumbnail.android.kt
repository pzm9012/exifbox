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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fmyron.exifbox.domain.PhotoAssetRef
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
actual fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier,
    contentScale: ContentScale,
    highResolution: Boolean,
) {
    var showPlaceholder by remember(asset.uriOrPath) { mutableStateOf(false) }
    val bgColor = if (highResolution) Color.Transparent else MiuixTheme.colorScheme.secondaryContainer
    Box(
        modifier = modifier.background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = asset.uriOrPath,
            contentDescription = asset.fileName,
            contentScale = contentScale,
            onLoading = { showPlaceholder = false },
            onSuccess = { showPlaceholder = false },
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
