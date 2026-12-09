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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PhotoAssetRef
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberSInt32Type
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.Photos.PHAsset
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsResizeModeExact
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

/** 缩略图允许的最大解码边长；查看器上限用 commonMain 的 VIEWER_MAX_PIXEL_SIZE。 */
private const val THUMBNAIL_MAX_PIXEL_SIZE = 512

@Composable
actual fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier,
    contentScale: ContentScale,
    highResolution: Boolean,
    onImageSizeLoaded: ((IntSize) -> Unit)?,
) {
    var bitmap by remember(asset.id, asset.uriOrPath, highResolution) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(asset.id, asset.uriOrPath, highResolution) {
        val loaded = loadIosThumbnailBitmap(asset, highResolution)
        bitmap = loaded
        if (loaded != null && loaded.width > 0 && loaded.height > 0) {
            onImageSizeLoaded?.invoke(IntSize(loaded.width, loaded.height))
        }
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
            val maxPixels = if (highResolution) VIEWER_MAX_PIXEL_SIZE else THUMBNAIL_MAX_PIXEL_SIZE
            downsampleImageFile(asset.uriOrPath, maxPixels)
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

/**
 * 把磁盘上的图片降采样到 [maxPixelSize] 以内再交给 Compose。
 * 之前对文件型资产直接 `UIImage.imageWithContentsOfFile` 全尺寸解码、整图 JPEG 重编码，
 * 全屏查看 48MP 级别照片时会同时存在多份全尺寸缓冲，容易触发 OOM。
 * 这里只做显示用途的降采样，不写回文件，不触碰「像素零重编码」红线。
 */
private fun downsampleImageFile(path: String, maxPixelSize: Int): UIImage? {
    val nsData = NSData.dataWithContentsOfFile(path) ?: return null
    val cfData: CFDataRef = (CFBridgingRetain(nsData) ?: return null).reinterpret()
    try {
        val source = CGImageSourceCreateWithData(cfData, null) ?: return null
        try {
            val options = CFDictionaryCreateMutable(
                kCFAllocatorDefault,
                3,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            ) ?: return null
            try {
                CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
                CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
                memScoped {
                    val maxPixelVar = alloc<IntVar>().apply { value = maxPixelSize }
                    val number = CFNumberCreate(kCFAllocatorDefault, kCFNumberSInt32Type, maxPixelVar.ptr)
                    if (number != null) {
                        CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, number)
                        CFRelease(number)
                    }
                }
                val cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0u, options) ?: return null
                return try {
                    UIImage.imageWithCGImage(cgImage)
                } finally {
                    CFRelease(cgImage)
                }
            } finally {
                CFRelease(options)
            }
        } finally {
            CFRelease(source)
        }
    } finally {
        CFBridgingRelease(cfData)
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
            resizeMode = if (highResolution) {
                PHImageRequestOptionsResizeModeExact
            } else {
                PHImageRequestOptionsResizeModeFast
            }
            synchronous = false
        }
        val targetSize = if (highResolution) {
            CGSizeMake(VIEWER_MAX_PIXEL_SIZE.toDouble(), VIEWER_MAX_PIXEL_SIZE.toDouble())
        } else {
            CGSizeMake(240.0, 240.0)
        }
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
