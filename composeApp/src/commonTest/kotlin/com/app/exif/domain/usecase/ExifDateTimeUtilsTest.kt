package com.app.exif.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExifDateTimeUtilsTest {

    @Test
    fun parseValidExifDateTimeAndFormat() {
        val parsed = ExifDateTimeUtils.parse("2024:02:29 14:30:22")
        assertEquals(ExifDateTimeParts(2024, 2, 29, 14, 30, 22), parsed)
        assertEquals("2024:02:29 14:30:22", ExifDateTimeUtils.format(parsed!!))
    }

    @Test
    fun parseRejectsInvalidLeapDayAndOutOfRangeValues() {
        assertNull(ExifDateTimeUtils.parse("2023:02:29 12:00:00"))
        assertNull(ExifDateTimeUtils.parse("2023:13:01 00:00:00"))
        assertNull(ExifDateTimeUtils.parse("2023:05:01 25:00:00"))
        assertNull(ExifDateTimeUtils.parse("invalid"))
        assertNull(ExifDateTimeUtils.parse(null))
    }

    @Test
    fun daysInMonthRespectsLeapYearRules() {
        assertEquals(29, ExifDateTimeUtils.daysInMonth(2024, 2))
        assertEquals(28, ExifDateTimeUtils.daysInMonth(2023, 2))
        assertEquals(28, ExifDateTimeUtils.daysInMonth(1900, 2))
        assertEquals(29, ExifDateTimeUtils.daysInMonth(2000, 2))
        assertEquals(30, ExifDateTimeUtils.daysInMonth(2026, 4))
        assertEquals(31, ExifDateTimeUtils.daysInMonth(2026, 12))
    }

    @Test
    fun formatEpochMillisConvertsAccuratelyWithOffset() {
        // 1682922622000 ms == 2023-05-01T06:30:22Z == 2023-05-01 14:30:22 (+08:00)
        assertEquals(
            "2023-05-01 06:30:22",
            ExifDateTimeUtils.formatEpochMillisToDisplay(1682922622000L, offsetMinutes = 0),
        )
        assertEquals(
            "2023:05:01 14:30:22",
            ExifDateTimeUtils.formatEpochMillisToExif(1682922622000L, offsetMinutes = 8 * 60),
        )
        assertEquals(480, ExifDateTimeUtils.parseOffsetMinutes("+08:00"))
        assertEquals(-300, ExifDateTimeUtils.parseOffsetMinutes("-05:00"))
    }
}
