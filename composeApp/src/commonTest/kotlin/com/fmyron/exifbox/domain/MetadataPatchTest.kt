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
    fun timeOnlyPatchTouchesOnlyTimeTags() {
        val patch = MetadataPatch(newDateTimeOriginal = "2026:05:01 10:00:00")
        val tags = patch.touchedRawTags()
        assertEquals(ExifTagCatalog.TIME_TAG_NAMES, tags)
        assertFalse("Artist" in tags!!)
        assertFalse("Software" in tags)
        assertFalse("GPSLatitude" in tags)
    }

    @Test
    fun artistPatchTouchesOnlyArtistTag() {
        val patch = MetadataPatch(newArtist = "Alice")
        assertEquals(setOf("Artist"), patch.touchedRawTags())
        assertEquals(setOf("Software"), MetadataPatch(clearSoftware = true).touchedRawTags())
    }

    @Test
    fun locationPatchTouchesGpsTags() {
        val patch = MetadataPatch(newLatitudeWgs84 = 39.9, newLongitudeWgs84 = 116.4)
        assertEquals(ExifTagCatalog.GPS_TAG_NAMES, patch.touchedRawTags())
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
        assertTrue(ExifTagCatalog.TIME_TAG_NAMES.all { it in tags })
        assertTrue(ExifTagCatalog.GPS_TAG_NAMES.all { it in tags })
        assertTrue("Artist" in tags)
    }

    @Test
    fun privacyCleanupReturnsNullToMeanRestoreAll() {
        // 清理类补丁成组抹标签，逐个列举易漏，约定 null = 按快照全部可写标签恢复
        val patch = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.ALL_METADATA))
        assertNull(patch.touchedRawTags())
    }

    @Test
    fun emptyPatchTouchesNothing() {
        assertTrue(MetadataPatch().touchedRawTags()!!.isEmpty())
    }
}
