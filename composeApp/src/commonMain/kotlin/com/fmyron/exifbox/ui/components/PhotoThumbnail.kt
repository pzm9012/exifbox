package com.fmyron.exifbox.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import com.fmyron.exifbox.domain.PhotoAssetRef

/** 全屏查看器统一解码上限（边长）；Android / iOS 两端共用，避免各自维护后漂移。 */
const val VIEWER_MAX_PIXEL_SIZE: Int = 2048

@Composable
expect fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    highResolution: Boolean = false,
    onImageSizeLoaded: ((IntSize) -> Unit)? = null,
)
