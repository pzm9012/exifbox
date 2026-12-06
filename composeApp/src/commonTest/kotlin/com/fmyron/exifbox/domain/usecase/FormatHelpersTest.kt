package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 从两端仓库上移的共用格式化（`LatLonFormat` / `CameraParamFormat` / `pickCaptureTime`）回归保护：
 * 这些函数此前在 Android 与 iOS 各有一份，规则漂移正是它们被抽出的原因。
 */
class FormatHelpersTest {

    @Test
    fun latLonFormatKeepsSixDecimalsAndDirection() {
        assertEquals("31.2304° N, 121.4737° E", LatLonFormat.format(31.2304, 121.4737))
        assertEquals("33.8688° S, 70.6693° W", LatLonFormat.format(-33.8688, -70.6693))
        assertEquals("0.0° N, 0.0° E", LatLonFormat.format(0.0, 0.0))
    }

    @Test
    fun cameraParamsRoundToOneDecimal() {
        assertEquals("4.0mm", CameraParamFormat.focalLength(4.0))
        assertEquals("50.0mm", CameraParamFormat.focalLength(49.97))
        assertNull(CameraParamFormat.focalLength(0.0))
        assertNull(CameraParamFormat.focalLength(-1.0))

        assertEquals("+1.5 EV", CameraParamFormat.exposureBias(1.46))
        assertEquals("-2 EV", CameraParamFormat.exposureBias(-2.0))
        assertEquals("0 EV", CameraParamFormat.exposureBias(0.0))

        // 读不到（负数）与未知白平衡都返回 null，由调用方决定是否回退原始值
        assertNull(CameraParamFormat.flash(-1))
        assertNull(CameraParamFormat.whiteBalance(3))
    }

    @Test
    fun captureTimeFallbackOrder() {
        assertEquals(
            "explicit",
            ExifDateTimeUtils.pickCaptureTime("explicit", "original", "digitized", "modify"),
        )
        assertEquals(
            "original",
            ExifDateTimeUtils.pickCaptureTime(null, "original", "digitized", "modify"),
        )
        assertEquals(
            "digitized",
            ExifDateTimeUtils.pickCaptureTime(null, null, "digitized", "modify"),
        )
        assertEquals("modify", ExifDateTimeUtils.pickCaptureTime(null, null, null, "modify"))
        assertNull(ExifDateTimeUtils.pickCaptureTime(null, null, null, null))
    }
}
