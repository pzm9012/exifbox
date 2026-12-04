package com.app.exif.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.app.exif.domain.PhotoAssetRef

@Composable
expect fun PhotoThumbnail(
    asset: PhotoAssetRef,
    modifier: Modifier = Modifier,
)
