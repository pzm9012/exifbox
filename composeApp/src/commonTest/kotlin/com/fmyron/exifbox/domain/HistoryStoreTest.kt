package com.fmyron.exifbox.domain

import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryStoreTest {

    private fun sampleBatch(
        id: String,
        createdAtEpochMs: Long,
        reverted: Boolean = false,
        partiallyReverted: Boolean = false,
        restoreTags: Map<String, Set<String>?> = mapOf("asset_1" to setOf("Artist")),
    ) = HistoryBatchSummary(
        batchId = id,
        title = "IMG_$id.jpg",
        timestampLabel = "2026-12-08 10:30",
        createdAtEpochMs = createdAtEpochMs,
        photoCount = 1,
        reverted = reverted,
        partiallyReverted = partiallyReverted,
        badgeLabel = "克隆",
        snapshots = listOf(
            PhotoMetadataBundle(
                asset = PhotoAssetRef(
                    id = "asset_1",
                    uriOrPath = "content://media/external/images/media/1",
                    fileName = "IMG_1.jpg",
                    mimeType = "image/jpeg",
                    canModifyOriginal = true,
                ),
                structured = StructuredMetadata(
                    dateTimeOriginal = "2026:05:01 12:00:00",
                    latitudeWgs84 = 39.9,
                    longitudeWgs84 = 116.4,
                ),
                rawTags = listOf(
                    RawMetadataTag(
                        group = "EXIF",
                        key = "Artist",
                        displayValue = "Alice",
                        rawValue = "Alice",
                        isWritable = true,
                    ),
                ),
            ),
        ),
        restoreScopes = mapOf("asset_1" to setOf(RestoreScope.TAGS)),
        restoreTags = restoreTags,
    )

    @Test
    fun codecRoundTripsBatchesIncludingNullRestoreTags() {
        val original = listOf(
            sampleBatch("b1", createdAtEpochMs = 1_700_000_000_000L),
            sampleBatch(
                "b2",
                createdAtEpochMs = 1_700_000_100_000L,
                reverted = true,
                partiallyReverted = true,
                restoreTags = mapOf("asset_1" to null),
            ).copy(restoredAssetIds = setOf("asset_1")),
        )

        val encoded = HistoryCodec.encode(original)
        val decoded = HistoryCodec.decode(encoded)!!

        assertEquals(original, decoded)
        assertTrue("asset_1" in decoded[1].restoreTags)
        assertNull(decoded[1].restoreTags["asset_1"])
        assertEquals(emptyList(), decoded[1].pendingRestoreSnapshots)
    }

    @Test
    fun codecReturnsEmptyOnBlankButNullOnCorruptJson() {
        assertEquals(emptyList(), HistoryCodec.decode(""))
        assertEquals(emptyList(), HistoryCodec.decode("   "))
        // 坏 JSON 必须返回 null（损坏），不能当空历史——否则下一次保存会整份覆盖旧记录
        assertNull(HistoryCodec.decode("{not-valid-json"))
        assertNull(HistoryCodec.decode("""[{"batchId":1}]"""))
    }

    @Test
    fun retentionPolicyDropsBatchesOlderThan30DaysAndCapsAt100() {
        val now = 2_000_000_000_000L
        val fresh = (1..105).map { idx ->
            sampleBatch("fresh_$idx", createdAtEpochMs = now - idx * 60_000L)
        }
        val expired = sampleBatch("expired", createdAtEpochMs = now - HistoryRetentionPolicy.MAX_AGE_MS - 1_000L)
        val legacy = sampleBatch("legacy_zero", createdAtEpochMs = 0L)

        // 先测过期裁剪（少于 100 条时 legacy 保留、expired 被裁）
        val prunedAge = HistoryRetentionPolicy.prune(listOf(fresh.first(), expired, legacy), now)
        assertEquals(listOf("fresh_1", "legacy_zero"), prunedAge.map { it.batchId })

        // 再测 100 条上限（按最新在前保留前 100 条）
        val prunedCount = HistoryRetentionPolicy.prune(fresh, now)
        assertEquals(HistoryRetentionPolicy.MAX_BATCHES, prunedCount.size)
        assertEquals("fresh_1", prunedCount.first().batchId)
        assertEquals("fresh_100", prunedCount.last().batchId)
    }
}
