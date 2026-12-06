package com.fmyron.exifbox.domain.usecase

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoordTransformTest {

    @Test
    fun overseasCoordinatesPassThroughUnchanged() {
        val (lat, lon) = CoordTransform.wgs84ToGcj02(37.7749, -122.4194)
        assertEquals(37.7749, lat)
        assertEquals(-122.4194, lon)

        val (revLat, revLon) = CoordTransform.gcj02ToWgs84(35.6762, 139.6503)
        assertEquals(35.6762, revLat)
        assertEquals(139.6503, revLon)
    }

    @Test
    fun neighborsInsideBoundingBoxPassThroughUnchanged() {
        // 传统包围盒会把下述国家一并框进来；粗粒度轮廓必须把它们排除在 GCJ-02 之外（铁律 4）
        listOf(
            "首尔" to (37.5665 to 126.9780),
            "新加坡" to (1.3521 to 103.8198),
            "新德里" to (28.6139 to 77.2090),
            "乌兰巴托" to (47.8864 to 106.9057),
            "河内" to (21.0278 to 105.8342),
            "阿拉木图" to (43.2220 to 76.8512),
            "符拉迪沃斯托克" to (43.1155 to 131.8855),
        ).forEach { (name, coords) ->
            val (lat, lon) = CoordTransform.wgs84ToGcj02(coords.first, coords.second)
            assertEquals(coords.first, lat, "$name 不应做 GCJ-02 偏移（纬度）")
            assertEquals(coords.second, lon, "$name 不应做 GCJ-02 偏移（经度）")
        }
    }

    @Test
    fun chinaCoordinatesOffsetAndRoundTripWithinTolerance() {
        // 主要城市（含矩形补齐的海南/台湾）都应划入「域内」并产生偏移，逆变换可回到原值
        listOf(
            "北京" to (39.9042 to 116.4074),
            "上海" to (31.2304 to 121.4737),
            "广州" to (23.1291 to 113.2644),
            "成都" to (30.5728 to 104.0668),
            "乌鲁木齐" to (43.8256 to 87.6168),
            "拉萨" to (29.6520 to 91.1721),
            "哈尔滨" to (45.8038 to 126.5350),
            "海口" to (20.0434 to 110.3259),
            "台北" to (25.0330 to 121.5654),
        ).forEach { (name, coords) ->
            val wgsLat = coords.first
            val wgsLon = coords.second
            val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(wgsLat, wgsLon)
            assertTrue(abs(gcjLat - wgsLat) > 0.0005, "$name 应产生 GCJ-02 纬度偏移")
            assertTrue(abs(gcjLon - wgsLon) > 0.0005, "$name 应产生 GCJ-02 经度偏移")

            val (recoveredLat, recoveredLon) = CoordTransform.gcj02ToWgs84(gcjLat, gcjLon)
            assertTrue(abs(recoveredLat - wgsLat) < 1e-4, "$name 逆变换纬度应回到原值")
            assertTrue(abs(recoveredLon - wgsLon) < 1e-4, "$name 逆变换经度应回到原值")
        }
    }
}
