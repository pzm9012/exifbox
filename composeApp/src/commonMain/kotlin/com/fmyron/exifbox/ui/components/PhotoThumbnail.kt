package com.fmyron.exifbox.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.fmyron.exifbox.domain.PhotoAssetRef

@Composable
expect fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    highResolution: Boolean = false,
)
