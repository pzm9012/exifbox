package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.RestoreScope
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 撤销回写范围的判定：有精确 touched 集合时以它为准，只有全量清理才退回分组过滤。
 * 这里锁死「raw tag 改/删时间、GPS 标签后撤销仍能恢复」这条曾被过度收紧的路径。
 */
class RestoreTagSelectorTest {

    private val snapshot = mapOf(
        "DateTimeOriginal" to "2026:05:01 12:00:00",
        "GPSLatitude" to "39/1,54/1,900/100",
        "Artist" to "Alice",
        "Software" to "ExifBox",
        "Make" to "OPPO",
    )

    @Test
    fun touchedTagsWinOverScopeGroupingForRawTagEdits() {
        // raw tag 编辑/删除时间、GPS 标签时 scope 只会记为 TAGS：
        // 若再套一层分组过滤，这两类标签会被误判成「没动过」而撤销不回来
        val restored = RestoreTagSelector.select(
            originalWritable = snapshot,
            restoreScopes = setOf(RestoreScope.TAGS),
            touchedRawTags = setOf("DateTimeOriginal", "GPSLatitude"),
        )
        assertEquals(setOf("DateTimeOriginal", "GPSLatitude"), restored.keys)
    }

    @Test
    fun locationOnlyPrivacyCleanupRestoresOnlyGpsTagsWhenTouchedIsNull() {
        val restored = RestoreTagSelector.select(
            originalWritable = snapshot,
            restoreScopes = setOf(RestoreScope.LOCATION),
            touchedRawTags = null,
        )
        assertEquals(setOf("GPSLatitude"), restored.keys)
    }

    @Test
    fun allMetadataCleanupRestoresEveryWritableTag() {
        val restored = RestoreTagSelector.select(
            originalWritable = snapshot,
            restoreScopes = RestoreScope.entries.toSet(),
            touchedRawTags = null,
        )
        assertEquals(snapshot, restored)
    }

    @Test
    fun emptyTouchedSetRestoresNothing() {
        assertEquals(
            emptyMap(),
            RestoreTagSelector.select(snapshot, setOf(RestoreScope.TAGS), emptySet()),
        )
    }

    @Test
    fun selectRemovalsRemovesClonedTimeTagMissingFromOriginalDespiteTagsOnlyScope() {
        // 克隆 DateTimeDigitized 时 scope 只记为 TAGS，touchedRawTags 为 {"DateTimeDigitized"}；
        // 目标原本缺少该字段，撤销时必须将其删掉而不能残留。
        val removals = RestoreTagSelector.selectRemovals(
            inspectedTags = listOf("DateTimeOriginal", "DateTimeDigitized", "DateTime", "Artist"),
            existingWritableKeys = setOf("Artist"),
            protectedTags = ExifTagCatalog.PROTECTED_TAG_NAMES,
            nonRoundtripTags = setOf("UserComment"),
            restoreScopes = setOf(RestoreScope.TAGS),
            touchedRawTags = setOf("DateTimeDigitized"),
            locationReadable = true,
        )
        assertEquals(listOf("DateTimeDigitized"), removals)
    }

    @Test
    fun selectRemovalsProtectsUnreadableGpsTagsAndNarrowsCoordinateEdits() {
        val coordinateOnly = RestoreTagSelector.selectRemovals(
            inspectedTags = ExifTagCatalog.GPS_TAG_NAMES,
            existingWritableKeys = emptySet(),
            protectedTags = ExifTagCatalog.PROTECTED_TAG_NAMES,
            nonRoundtripTags = setOf("UserComment"),
            restoreScopes = setOf(RestoreScope.LOCATION),
            touchedRawTags = ExifTagCatalog.GPS_COORDINATE_TAG_NAMES,
            locationReadable = true,
        )
        assertEquals(ExifTagCatalog.GPS_COORDINATE_TAG_NAMES, coordinateOnly.toSet())

        val unreadable = RestoreTagSelector.selectRemovals(
            inspectedTags = ExifTagCatalog.GPS_TAG_NAMES,
            existingWritableKeys = emptySet(),
            protectedTags = ExifTagCatalog.PROTECTED_TAG_NAMES,
            nonRoundtripTags = setOf("UserComment"),
            restoreScopes = setOf(RestoreScope.LOCATION),
            touchedRawTags = ExifTagCatalog.GPS_COORDINATE_TAG_NAMES,
            locationReadable = false,
        )
        assertEquals(emptyList(), unreadable)
    }
}
