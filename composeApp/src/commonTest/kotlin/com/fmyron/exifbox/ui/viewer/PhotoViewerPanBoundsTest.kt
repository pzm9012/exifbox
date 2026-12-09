package com.fmyron.exifbox.ui.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoViewerPanBoundsTest {

    @Test
    fun portraitPhotoOnLandscapeTabletDoesNotDriftHorizontallyAtModerateZoom() {
        // 1200x800 平板横屏容器，展示 3:4 竖图（拟合后 600x800）
        val bounds = calculateViewerPanBounds(
            containerSize = IntSize(1200, 800),
            imageSize = IntSize(3000, 4000),
            scale = 2f,
        )
        // 600 * 2 = 1200 == containerWidth -> 水平不允许拖出空白
        assertEquals(0f, bounds.x, 0.01f)
        // (800 * 2 - 800) / 2 = 400
        assertEquals(400f, bounds.y, 0.01f)
    }

    @Test
    fun portraitPhotoOnLandscapeTabletAllowsExactHorizontalPanAtHighZoom() {
        val bounds = calculateViewerPanBounds(
            containerSize = IntSize(1200, 800),
            imageSize = IntSize(3000, 4000),
            scale = 3f,
        )
        // (600 * 3 - 1200) / 2 = 300
        assertEquals(300f, bounds.x, 0.01f)
        // (800 * 3 - 800) / 2 = 800
        assertEquals(800f, bounds.y, 0.01f)
    }

    @Test
    fun widePhotoOnPortraitScreenClampsVerticalPanUntilImageExceedsHeight() {
        // 1000x2000 竖屏容器，展示 2:1 横图（拟合后 1000x500）
        val bounds = calculateViewerPanBounds(
            containerSize = IntSize(1000, 2000),
            imageSize = IntSize(4000, 2000),
            scale = 3f,
        )
        // (1000 * 3 - 1000) / 2 = 1000
        assertEquals(1000f, bounds.x, 0.01f)
        // 500 * 3 = 1500 < 2000 -> 纵向保持居中
        assertEquals(0f, bounds.y, 0.01f)
    }

    @Test
    fun unknownImageSizeFallsBackToContainerDimensions() {
        val bounds = calculateViewerPanBounds(
            containerSize = IntSize(1200, 800),
            imageSize = IntSize.Zero,
            scale = 2f,
        )
        assertTrue(abs(bounds.x - 600f) < 0.01f)
        assertTrue(abs(bounds.y - 400f) < 0.01f)
    }

    @Test
    fun unzoomedScaleReturnsZeroOffset() {
        assertEquals(
            Offset.Zero,
            calculateViewerPanBounds(IntSize(1200, 800), IntSize(3000, 4000), 1f),
        )
    }
}
