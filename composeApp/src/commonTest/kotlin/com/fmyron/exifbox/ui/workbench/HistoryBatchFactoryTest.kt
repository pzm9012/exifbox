package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.RestoreScope
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 撤销批次的唯一组装入口（克隆/保存共用）：锁死「快照跟随重命名」与「只回写本批次动过的字段」
 * 这两个曾经各自手写、反复出缺陷的规则。
 */
class HistoryBatchFactoryTest {

    private fun bundle(id: String, uri: String = "content://old/$id") = PhotoMetadataBundle(
        asset = PhotoAssetRef(
            id = id,
            uriOrPath = uri,
            fileName = "IMG_$id.jpg",
            mimeType = "image/jpeg",
            canModifyOriginal = true,
        ),
        structured = StructuredMetadata(dateTimeOriginal = "2026:05:01 12:00:00"),
        rawTags = emptyList(),
    )

    @Test
    fun followsRenamedUriAndKeysRestoreScopesByNewId() {
        val batch = HistoryBatchFactory.build(
            batchId = "batch_1",
            title = "IMG_1.jpg",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("1")),
            patchByAssetId = mapOf("1" to MetadataPatch(newArtist = "张三")),
            resultByAssetId = mapOf("1" to SaveResult(assetId = "1", success = true, newAssetId = "content://new/1")),
        )

        // SAF 重命名换 URI 后，撤销必须打到新地址；scopes/tags 也要按新 key 查得到
        assertEquals("content://new/1", batch.snapshots.single().asset.uriOrPath)
        assertEquals("content://new/1", batch.snapshots.single().asset.id)
        assertEquals(setOf(RestoreScope.TAGS), batch.restoreScopes["content://new/1"])
        assertEquals(setOf("Artist"), batch.restoreTags["content://new/1"])
        assertEquals(1, batch.photoCount)
        assertFalse(batch.reverted)
    }

    @Test
    fun withoutRenameKeepsOriginalAssetAndPassesBadgeThrough() {
        val batch = HistoryBatchFactory.build(
            batchId = "batch_2",
            title = "克隆 2 张",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("1"), bundle("2")),
            patchByAssetId = mapOf("1" to MetadataPatch(), "2" to MetadataPatch()),
            resultByAssetId = mapOf(
                "1" to SaveResult(assetId = "1", success = true),
                "2" to SaveResult(assetId = "2", success = true),
            ),
            badgeLabel = "克隆",
        )

        assertEquals("content://old/1", batch.snapshots[0].asset.uriOrPath)
        assertEquals("克隆", batch.badgeLabel)
        assertEquals(2, batch.photoCount)
        // 空补丁没有动过任何字段：撤销时什么都不需要回写
        assertEquals(emptySet(), batch.restoreScopes["1"])
        assertEquals(emptySet(), batch.restoreTags["1"])
    }

    @Test
    fun followRenamesMigratesEarlierBatchesAndLeavesUnrelatedUntouched() {
        val earlier = HistoryBatchFactory.build(
            batchId = "batch_1",
            title = "IMG_1.jpg",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("1")),
            patchByAssetId = mapOf("1" to MetadataPatch(newArtist = "张三")),
            resultByAssetId = mapOf("1" to SaveResult(assetId = "1", success = true)),
        )
        val unrelated = HistoryBatchFactory.build(
            batchId = "batch_0",
            title = "IMG_2.jpg",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("2")),
            patchByAssetId = mapOf("2" to MetadataPatch(newSoftware = "ExifBox")),
            resultByAssetId = mapOf("2" to SaveResult(assetId = "2", success = true)),
        )

        val migrated = HistoryBatchFactory.followRenames(
            batches = listOf(earlier, unrelated),
            renamedUriByOldId = mapOf("1" to "content://new/1"),
        )

        val updatedEarlier = migrated[0]
        assertEquals("content://new/1", updatedEarlier.snapshots.single().asset.id)
        assertEquals("content://new/1", updatedEarlier.snapshots.single().asset.uriOrPath)
        assertEquals(setOf(RestoreScope.TAGS), updatedEarlier.restoreScopes["content://new/1"])
        assertEquals(setOf("Artist"), updatedEarlier.restoreTags["content://new/1"])
        assertEquals(unrelated, migrated[1])
    }

    @Test
    fun blockingNewerBatchDetectsSameTagConflictAndIgnoresDisjointOrReverted() {
        val b1Artist = HistoryBatchFactory.build(
            batchId = "batch_1",
            title = "修改 1",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("1")),
            patchByAssetId = mapOf("1" to MetadataPatch(newArtist = "Alice")),
            resultByAssetId = mapOf("1" to SaveResult(assetId = "1", success = true)),
        )
        val b2Software = HistoryBatchFactory.build(
            batchId = "batch_2",
            title = "修改 2",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("1")),
            patchByAssetId = mapOf("1" to MetadataPatch(newSoftware = "ExifBox")),
            resultByAssetId = mapOf("1" to SaveResult(assetId = "1", success = true)),
        )
        val b3Artist = HistoryBatchFactory.build(
            batchId = "batch_3",
            title = "修改 3",
            timestampLabel = "刚刚",
            succeededBundles = listOf(bundle("1")),
            patchByAssetId = mapOf("1" to MetadataPatch(newArtist = "Bob")),
            resultByAssetId = mapOf("1" to SaveResult(assetId = "1", success = true)),
        )

        // batch_2 只改 Software，不阻塞 batch_1（Artist）
        assertNull(HistoryBatchFactory.blockingNewerBatch(listOf(b2Software, b1Artist), b1Artist))

        // batch_3 改过同照片的 Artist，应阻塞 batch_1
        assertEquals(
            "batch_3",
            HistoryBatchFactory.blockingNewerBatch(listOf(b3Artist, b2Software, b1Artist), b1Artist)?.batchId,
        )

        // batch_3 已撤销后，不再阻塞 batch_1
        assertNull(
            HistoryBatchFactory.blockingNewerBatch(
                listOf(b3Artist.copy(reverted = true), b2Software, b1Artist),
                b1Artist,
            ),
        )
    }
}
