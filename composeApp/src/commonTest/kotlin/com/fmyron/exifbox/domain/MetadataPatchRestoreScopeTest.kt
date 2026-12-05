package com.fmyron.exifbox.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 撤销只恢复「本次补丁动过的字段」：这里锁死补丁 → 恢复范围 的映射。
 * 映射错了的后果是撤销顺带改写用户没编辑过的相册日期/定位，属于数据事故。
 */
class MetadataPatchRestoreScopeTest {

    @Test
    fun timeOnlyEditRestoresTimeOnly() {
        val patch = MetadataPatch(newDateTimeOriginal = "2026:02:02 08:00:00")
        assertEquals(setOf(RestoreScope.TIME), patch.touchedRestoreScopes())
    }

    @Test
    fun locationOnlyEditRestoresLocationOnly() {
        assertEquals(
            setOf(RestoreScope.LOCATION),
            MetadataPatch(newLatitudeWgs84 = 39.9, newLongitudeWgs84 = 116.4).touchedRestoreScopes(),
        )
        assertEquals(
            setOf(RestoreScope.LOCATION),
            MetadataPatch(clearLocation = true).touchedRestoreScopes(),
        )
    }

    @Test
    fun privacyPresetsMapToTheirOwnScopes() {
        assertEquals(
            setOf(RestoreScope.LOCATION),
            MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.LOCATION)).touchedRestoreScopes(),
        )
        assertEquals(
            setOf(RestoreScope.TIME),
            MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.TIME)).touchedRestoreScopes(),
        )
        assertEquals(
            setOf(RestoreScope.TAGS),
            MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.DEVICE)).touchedRestoreScopes(),
        )
        assertEquals(
            setOf(RestoreScope.TIME, RestoreScope.LOCATION, RestoreScope.TAGS),
            MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.ALL_METADATA)).touchedRestoreScopes(),
        )
    }

    @Test
    fun tagEditsRestoreTags() {
        assertTrue(RestoreScope.TAGS in MetadataPatch(newArtist = "Alice").touchedRestoreScopes())
        assertTrue(RestoreScope.TAGS in MetadataPatch(rawTagRemovals = listOf("exif:Artist")).touchedRestoreScopes())
        assertTrue(
            RestoreScope.TAGS in MetadataPatch(rawTagOverrides = mapOf("exif:Artist" to "Bob"))
                .touchedRestoreScopes(),
        )
    }

    @Test
    fun renameOnlyEditDoesNotTouchMetadata() {
        // 只重命名不改元数据：撤销不该回写任何标签
        assertEquals(emptySet(), MetadataPatch(renameToShootingTime = true).touchedRestoreScopes())
    }
}
