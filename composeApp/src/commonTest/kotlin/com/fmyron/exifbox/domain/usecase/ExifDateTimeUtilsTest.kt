package com.fmyron.exifbox.domain.usecase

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

    @Test
    fun addSecondsHandlesDayMonthAndYearBoundaries() {
        assertEquals("2024:02:29 00:00:00", ExifDateTimeUtils.addSeconds("2024:02:28 23:59:59", 1))
        assertEquals("2023:03:01 00:00:00", ExifDateTimeUtils.addSeconds("2023:02:28 23:59:59", 1))
        assertEquals("2022:12:31 23:59:59", ExifDateTimeUtils.addSeconds("2023:01:01 00:00:00", -1))
        assertEquals("2024:03:01 00:00:00", ExifDateTimeUtils.addSeconds("2024:02:29 00:00:00", 86_400))
        assertEquals("2025:01:01 00:00:00", ExifDateTimeUtils.addSeconds("2024:12:31 23:59:59", 1))
        assertNull(ExifDateTimeUtils.addSeconds(null, 60))
        assertNull(ExifDateTimeUtils.addSeconds("not-a-date", 60))
    }

    @Test
    fun parseFlexibleSupportsCommonKeyboardFormats() {
        assertEquals(
            ExifDateTimeParts(2026, 12, 5, 10, 12, 45),
            ExifDateTimeUtils.parseFlexible("2026-12-05 10:12:45"),
        )
        assertEquals(
            ExifDateTimeParts(2026, 1, 5, 8, 5, 0),
            ExifDateTimeUtils.parseFlexible("2026/1/5 8:5"),
        )
        assertEquals(
            ExifDateTimeParts(2024, 2, 29, 23, 59, 59),
            ExifDateTimeUtils.parseFlexible("2024.02.29T23:59:59"),
        )
        assertNull(ExifDateTimeUtils.parseFlexible("2023-02-29 12:00:00"))
        assertNull(ExifDateTimeUtils.parseFlexible("not-a-date"))
    }

    @Test
    fun buildShootingTimeFileNameFormatsAndPreservesExtension() {
        assertEquals(
            "IMG_20261205_101245.jpg",
            ExifDateTimeUtils.buildShootingTimeFileName("2026:12:05 10:12:45", "DSC0001.jpg"),
        )
        assertEquals(
            "IMG_20261205_101245.png",
            ExifDateTimeUtils.buildShootingTimeFileName("2026:12:05 10:12:45", "photo.png"),
        )
        assertEquals(
            "IMG_20261205_101245.jpg",
            ExifDateTimeUtils.buildShootingTimeFileName("2026:12:05 10:12:45", "noext"),
        )
        assertNull(ExifDateTimeUtils.buildShootingTimeFileName(null, "a.jpg"))
    }

    @Test
    fun addSecondsRejectsOutOfRangeYearOverflow() {
        assertNull(ExifDateTimeUtils.addSeconds("2100:12:31 23:59:59", 1))
        assertNull(ExifDateTimeUtils.addSeconds("1900:01:01 00:00:00", -1))
    }
}
