@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PhotoAssetRef
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Photos.PHAsset
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsResizeModeFast
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Image as SymbolImage
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.coroutines.resume

@Composable
actual fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier,
    contentScale: ContentScale,
    highResolution: Boolean,
) {
    var bitmap by remember(asset.id, asset.uriOrPath, highResolution) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(asset.id, asset.uriOrPath, highResolution) {
        bitmap = loadIosThumbnailBitmap(asset, highResolution)
    }

    val bgColor = if (highResolution) Color.Transparent else MiuixTheme.colorScheme.secondaryContainer
    Box(
        modifier = modifier.background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = asset.fileName,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.SymbolImage),
                contentDescription = asset.fileName,
                tint = MiuixTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private suspend fun loadIosThumbnailBitmap(
    asset: PhotoAssetRef,
    highResolution: Boolean,
): ImageBitmap? {
    val phAsset = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(asset.id), null).firstObject as? PHAsset
    val uiImage: UIImage? = if (phAsset != null) {
        requestThumbnailUiImage(phAsset, highResolution)
    } else {
        withContext(Dispatchers.Default) {
            UIImage.imageWithContentsOfFile(asset.uriOrPath)
        }
    }
    if (uiImage == null) return null

    return withContext(Dispatchers.Default) {
        runCatching {
            val jpegData = UIImageJPEGRepresentation(uiImage, if (highResolution) 0.9 else 0.85)
                ?: return@withContext null
            val bytes = jpegData.toByteArray()
            if (bytes.isEmpty()) return@withContext null
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        }.getOrNull()
    }
}

private suspend fun requestThumbnailUiImage(
    phAsset: PHAsset,
    highResolution: Boolean,
): UIImage? =
    suspendCancellableCoroutine { cont ->
        val options = PHImageRequestOptions().apply {
            networkAccessAllowed = true
            deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
            resizeMode = PHImageRequestOptionsResizeModeFast
            synchronous = false
        }
        val targetSize = if (highResolution) CGSizeMake(1920.0, 1920.0) else CGSizeMake(240.0, 240.0)
        val contentMode = if (highResolution) PHImageContentModeAspectFit else PHImageContentModeAspectFill
        val requestId = PHImageManager.defaultManager().requestImageForAsset(
            asset = phAsset,
            targetSize = targetSize,
            contentMode = contentMode,
            options = options,
        ) { image, _ ->
            if (cont.isActive) {
                cont.resume(image)
            }
        }
        cont.invokeOnCancellation {
            PHImageManager.defaultManager().cancelImageRequest(requestId)
        }
    }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size <= 0) return ByteArray(0)
    return ByteArray(size).apply {
        usePinned { pinned ->
            memcpy(pinned.addressOf(0), bytes, length)
        }
    }
}
