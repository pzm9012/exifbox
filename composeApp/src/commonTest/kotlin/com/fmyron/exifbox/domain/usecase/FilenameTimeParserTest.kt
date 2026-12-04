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
}
