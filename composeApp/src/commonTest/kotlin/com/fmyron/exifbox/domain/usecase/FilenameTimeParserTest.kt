package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FilenameTimeParserTest {

    @Test
    fun parsesStandardAndScreenshotFileNames() {
        assertEquals(
            "2023:05:01 14:30:22",
            FilenameTimeParser.extractExifDateTime("IMG_20230501_143022.jpg"),
        )
        assertEquals(
            "2023:05:01 14:30:22",
            FilenameTimeParser.extractExifDateTime("Screenshot_2023-05-01-14-30-22-123.png"),
        )
        assertEquals(
            "2023:05:01 14:30:22",
            FilenameTimeParser.extractExifDateTimeOrWechat("IMG_20230501_143022.jpg"),
        )
    }

    @Test
    fun parsesWechatTimestampIntoExifDateTime() {
        assertEquals(
            1682922622000L,
            FilenameTimeParser.extractWechatEpochMillis("mmexport1682922622000.jpg"),
        )
        assertEquals(
            "2023:05:01 14:30:22",
            FilenameTimeParser.extractExifDateTimeOrWechat("mmexport1682922622000.jpg", offsetMinutes = 8 * 60),
        )
        assertEquals(
            "2023:05:01 14:30:22",
            FilenameTimeParser.extractExifDateTimeOrWechat("wx_camera_1682922622000.jpg", offsetMinutes = 8 * 60),
        )
    }

    @Test
    fun rejectsUnmatchedAndInvalidDateFilenames() {
        assertNull(FilenameTimeParser.extractExifDateTimeOrWechat("vacation_cover.jpg"))
        assertNull(FilenameTimeParser.extractExifDateTimeOrWechat("IMG_20230229_120000.jpg"))
    }

    @Test
    fun rejectsYearsOutsideValidExifRange() {
        assertNull(FilenameTimeParser.extractExifDateTime("IMG_00000101_120000.jpg"))
        assertNull(FilenameTimeParser.extractExifDateTime("IMG_18991231_235959.jpg"))
        assertNull(FilenameTimeParser.extractExifDateTime("IMG_21010101_000000.jpg"))
        assertEquals("1900:01:01 00:00:00", FilenameTimeParser.extractExifDateTime("IMG_19000101_000000.jpg"))
        assertEquals("2100:12:31 23:59:59", FilenameTimeParser.extractExifDateTime("IMG_21001231_235959.jpg"))
    }
}
