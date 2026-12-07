package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 标签目录语义守护：目录是两端隐私清理与克隆排除的唯一事实源，
 * 这些断言锁死「清单之间必须成立的关系」，防止未来增删标签时悄悄破坏语义。
 */
class ExifTagCatalogTest {

    @Test
    fun catalogListsArePopulatedAndDuplicateFree() {
        // 不再断言具体条数：条数是实现细节，增删一个标签就误报；真正要守的是
        // 「每类清单都非空、无重复」，以及下面几个语义关系（覆盖边缘标签、互斥/包含）
        val groups = listOf(
            "GPS" to ExifTagCatalog.GPS_TAG_NAMES,
            "TIME" to ExifTagCatalog.TIME_TAG_NAMES,
            "DEVICE" to ExifTagCatalog.DEVICE_TAG_NAMES,
            "PROTECTED" to ExifTagCatalog.PROTECTED_TAG_NAMES,
            "READ_ONLY" to ExifTagCatalog.READ_ONLY_TAG_NAMES,
        )
        groups.forEach { (name, tags) ->
            assertTrue(tags.isNotEmpty(), "$name 清单不应为空")
            assertEquals(tags.size, tags.toSet().size, "$name 清单不应有重复标签")
            assertTrue(tags.none { it.isBlank() }, "$name 清单不应有空标签名")
        }
    }

    @Test
    fun readOnlyTimezoneTagsArePartOfTimeCleanup() {
        // OffsetTime* 只读不写，但 TIME 隐私清理必须能一并清除（产品规则）
        assertTrue(ExifTagCatalog.READ_ONLY_TAG_NAMES.all { it in ExifTagCatalog.TIME_TAG_NAMES })
    }

    @Test
    fun protectedTagsNeverOverlapCleanupLists() {
        // 方向/色彩/宽高不参与任何隐私清理
        assertTrue(ExifTagCatalog.PROTECTED_TAG_NAMES.none { it in ExifTagCatalog.GPS_TAG_NAMES })
        assertTrue(ExifTagCatalog.PROTECTED_TAG_NAMES.none { it in ExifTagCatalog.TIME_TAG_NAMES })
        assertTrue(ExifTagCatalog.PROTECTED_TAG_NAMES.none { it in ExifTagCatalog.DEVICE_TAG_NAMES })
    }

    @Test
    fun gpsTimeDeviceListsArePairwiseDisjoint() {
        // GPS / TIME / DEVICE 三类清理项互不重叠，保证 ALL_METADATA 全清无重复也无遗漏
        assertTrue(ExifTagCatalog.GPS_TAG_NAMES.none { it in ExifTagCatalog.TIME_TAG_NAMES })
        assertTrue(ExifTagCatalog.GPS_TAG_NAMES.none { it in ExifTagCatalog.DEVICE_TAG_NAMES })
        assertTrue(ExifTagCatalog.TIME_TAG_NAMES.none { it in ExifTagCatalog.DEVICE_TAG_NAMES })
    }

    @Test
    fun wellKnownEdgeTagsAreCovered() {
        // 此前 iOS 漂移遗漏过的边缘标签逐一点名，防止再漂移
        listOf(
            "GPSDestLatitude", "GPSDestLongitude", "GPSDestLatitudeRef", "GPSDestLongitudeRef",
            "GPSDestBearing", "GPSDestBearingRef", "GPSDestDistance", "GPSDestDistanceRef",
            "GPSDifferential", "GPSHPositioningError",
            "GPSSatellites", "GPSStatus", "GPSDOP", "GPSMeasureMode", "GPSTrack",
            "GPSMapDatum", "GPSVersionID", "GPSProcessingMethod", "GPSAreaInformation",
        ).forEach { assertTrue(it in ExifTagCatalog.GPS_TAG_NAMES, "$it 应在 GPS 清理清单内") }
        listOf("SubSecTimeOriginal", "SubSecTimeDigitized", "SubSecTime").forEach {
            assertTrue(it in ExifTagCatalog.TIME_TAG_NAMES, "$it 应在 TIME 清理清单内")
        }
        assertTrue("UserComment" in ExifTagCatalog.DEVICE_TAG_NAMES)
        assertTrue(ExifTagCatalog.GPS_COORDINATE_TAG_NAMES.all { it in ExifTagCatalog.GPS_TAG_NAMES })
        assertEquals(
            setOf("GPSLatitude", "GPSLatitudeRef", "GPSLongitude", "GPSLongitudeRef"),
            ExifTagCatalog.GPS_COORDINATE_TAG_NAMES,
        )
    }
}
