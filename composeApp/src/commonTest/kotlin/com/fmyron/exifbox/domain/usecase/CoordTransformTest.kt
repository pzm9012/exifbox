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
    fun chinaCoordinatesOffsetAndRoundTripWithinTolerance() {
        val wgsLat = 39.9042
        val wgsLon = 116.4074
        val (gcjLat, gcjLon) = CoordTransform.wgs84ToGcj02(wgsLat, wgsLon)

        assertTrue(abs(gcjLat - wgsLat) > 0.0005)
        assertTrue(abs(gcjLon - wgsLon) > 0.0005)

        val (recoveredLat, recoveredLon) = CoordTransform.gcj02ToWgs84(gcjLat, gcjLon)
        assertTrue(abs(recoveredLat - wgsLat) < 1e-4)
        assertTrue(abs(recoveredLon - wgsLon) < 1e-4)
    }
}
