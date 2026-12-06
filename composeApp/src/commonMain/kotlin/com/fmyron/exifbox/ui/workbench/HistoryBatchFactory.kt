package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.SaveResult

/**
 * 由「写入成功的照片」组装撤销批次（快照 + 还原范围）。
 *
 * 克隆与保存两条写入路径共用：快照跟随重命名、`restoreTags` 收窄这类易错逻辑
 * 此前各写一份，「克隆撤销覆盖无关标签」「重命名后撤销打旧 URI」两个缺陷都出在这种分叉上。
 */
object HistoryBatchFactory {

    fun build(
        batchId: String,
        title: String,
        timestampLabel: String,
        succeededBundles: List<PhotoMetadataBundle>,
        patchByAssetId: Map<String, MetadataPatch>,
        resultByAssetId: Map<String, SaveResult>,
        badgeLabel: String? = null,
    ): HistoryBatchSummary {
        val entries = succeededBundles.map { bundle ->
            // SAF renameDocument 会换 URI：快照要跟着新地址走，撤销才打得到文件
            val snapshot = bundle.copy(
                asset = bundle.asset.withRenamedUri(resultByAssetId[bundle.asset.id]?.newAssetId),
            )
            Entry(snapshot = snapshot, originalAssetId = bundle.asset.id)
        }
        return HistoryBatchSummary(
            batchId = batchId,
            title = title,
            timestampLabel = timestampLabel,
            photoCount = entries.size,
            reverted = false,
            snapshots = entries.map { it.snapshot },
            // 只记录本批次真正动过的字段与标签：撤销时据此收窄回写范围，避免旧值覆盖其它批次的新值
            restoreScopes = entries.associate {
                it.snapshot.asset.id to (patchByAssetId[it.originalAssetId]?.touchedRestoreScopes() ?: emptySet())
            },
            restoreTags = entries.associate {
                it.snapshot.asset.id to patchByAssetId[it.originalAssetId]?.touchedRawTags()
            },
            badgeLabel = badgeLabel,
        )
    }

    /**
     * SAF 重命名换 URI 后，同步迁移历史列表中已存在的旧批次快照与 scopes/tags 键。
     * 否则 Batch 1 改元数据、Batch 2 重命名后，去撤销 Batch 1 仍会打在失效的旧 URI 上。
     */
    fun followRenames(
        batches: List<HistoryBatchSummary>,
        renamedUriByOldId: Map<String, String>,
    ): List<HistoryBatchSummary> {
        if (renamedUriByOldId.isEmpty() || batches.isEmpty()) return batches
        return batches.map { batch ->
            if (batch.snapshots.none { it.asset.id in renamedUriByOldId }) {
                batch
            } else {
                val migratedSnapshots = batch.snapshots.map { snap ->
                    val newUri = renamedUriByOldId[snap.asset.id]
                    if (newUri == null) snap else snap.copy(asset = snap.asset.withRenamedUri(newUri))
                }
                val newIdByOldId = batch.snapshots.zip(migratedSnapshots)
                    .associate { (oldSnap, newSnap) -> oldSnap.asset.id to newSnap.asset.id }
                batch.copy(
                    snapshots = migratedSnapshots,
                    restoreScopes = batch.restoreScopes.mapKeys { (id, _) -> newIdByOldId[id] ?: id },
                    restoreTags = batch.restoreTags.mapKeys { (id, _) -> newIdByOldId[id] ?: id },
                )
            }
        }
    }

    /** 快照 bundle（asset 可能已换成重命名后的 URI）与写入前的原始 asset id（用于查补丁）。 */
    private data class Entry(
        val snapshot: PhotoMetadataBundle,
        val originalAssetId: String,
    )
}
