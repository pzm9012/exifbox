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
}
