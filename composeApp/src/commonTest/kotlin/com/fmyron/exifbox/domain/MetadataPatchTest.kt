package com.fmyron.exifbox.domain

import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `MetadataPatch.touchedRawTags()`：撤销时用来把「快照里全部可写标签」收窄成「本批次真正写过的标签」。
 *
 * 只按分组（RestoreScope）过滤不够：一次只改时间的撤销若把所有可写标签写回去，
 * 会覆盖用户在后续批次里改的作者/软件等字段。
 */
class MetadataPatchTest {

    @Test
    fun timeOnlyPatchTouchesOnlyWrittenTimeTags() {
        // 默认同步全部时间字段：写 DateTimeOriginal + DateTimeDigitized + DateTime
        val patch = MetadataPatch(newDateTimeOriginal = "2026:05:01 10:00:00")
        val tags = patch.touchedRawTags()
        assertEquals(setOf("DateTimeOriginal", "DateTimeDigitized", "DateTime"), tags)
        assertFalse("Artist" in tags!!)
        assertFalse("Software" in tags)
        assertFalse("GPSLatitude" in tags)
    }

    @Test
    fun timeOnlyPatchWithoutSyncTouchesOnlyDateTimeOriginal() {
        // 克隆固定传 syncAllTimeFields=false：撤销面不能扩张到另外两个时间字段，
        // 否则撤销克隆会把用户后来改过的 DateTime/DateTimeDigitized 覆盖回旧值
        val patch = MetadataPatch(newDateTimeOriginal = "2026:05:01 10:00:00", syncAllTimeFields = false)
        assertEquals(setOf("DateTimeOriginal"), patch.touchedRawTags())
    }

    @Test
    fun artistPatchTouchesOnlyArtistTag() {
        val patch = MetadataPatch(newArtist = "Alice")
        assertEquals(setOf("Artist"), patch.touchedRawTags())
        assertEquals(setOf("Software"), MetadataPatch(clearSoftware = true).touchedRawTags())
    }

    @Test
    fun locationPatchTouchesOnlyCoordinateTags() {
        val patch = MetadataPatch(newLatitudeWgs84 = 39.9, newLongitudeWgs84 = 116.4)
        val tags = patch.touchedRawTags()!!
        assertEquals(ExifTagCatalog.GPS_COORDINATE_TAG_NAMES, tags)
        assertFalse("GPSAltitude" in tags)
        assertFalse("GPSImgDirection" in tags)
    }

    @Test
    fun clearLocationTouchesFullGpsGroup() {
        assertEquals(ExifTagCatalog.GPS_TAG_NAMES, MetadataPatch(clearLocation = true).touchedRawTags())
    }

    @Test
    fun rawTagOverridesAndRemovalsAreIncluded() {
        val patch = MetadataPatch(
            rawTagOverrides = mapOf("Copyright" to "ACME"),
            rawTagRemovals = listOf("UserComment"),
        )
        val tags = patch.touchedRawTags()
        assertTrue(tags!!.containsAll(setOf("Copyright", "UserComment")))
        assertEquals(2, tags.size)
    }

    @Test
    fun combinedPatchUnionsEveryTouchedGroup() {
        val patch = MetadataPatch(
            newDateTimeOriginal = "2026:05:01 10:00:00",
            newArtist = "Alice",
            newLatitudeWgs84 = 39.9,
            newLongitudeWgs84 = 116.4,
        )
        val tags = patch.touchedRawTags()!!
        assertTrue(setOf("DateTimeOriginal", "DateTimeDigitized", "DateTime").all { it in tags })
        assertTrue(ExifTagCatalog.GPS_COORDINATE_TAG_NAMES.all { it in tags })
        assertFalse("GPSAltitude" in tags)
        assertTrue("Artist" in tags)
    }

    @Test
    fun allMetadataPrivacyCleanupReturnsNullToMeanRestoreAll() {
        // 仅全量清理返回 null（按快照全部可写标签恢复）
        val patch = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.ALL_METADATA))
        assertNull(patch.touchedRawTags())
    }

    @Test
    fun partialPrivacyCleanupTouchesOnlySelectedGroups() {
        // 仅清理定位不能返回 null，否则撤销时会把后续批次改过的作者/软件/时间一并覆盖回去
        // 分项清理同时删掉 XMP 的同类副本，所以 touchedRawTags 里必须带 "XMP"：
        // 撤销时才能把整块 XMP 原值写回，否则「清理 → 撤销」会永久丢掉 XMP 侧的数据
        val locationOnly = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.LOCATION))
        assertEquals(ExifTagCatalog.GPS_TAG_NAMES + "XMP", locationOnly.touchedRawTags())
        assertFalse("Artist" in locationOnly.touchedRawTags()!!)
        assertFalse("DateTimeOriginal" in locationOnly.touchedRawTags()!!)

        val timeOnly = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.TIME))
        assertEquals(ExifTagCatalog.TIME_TAG_NAMES + "XMP", timeOnly.touchedRawTags())

        val deviceOnly = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.DEVICE))
        assertEquals(ExifTagCatalog.DEVICE_TAG_NAMES + "XMP", deviceOnly.touchedRawTags())
    }

    @Test
    fun emptyPatchTouchesNothing() {
        assertTrue(MetadataPatch().touchedRawTags()!!.isEmpty())
    }
}
