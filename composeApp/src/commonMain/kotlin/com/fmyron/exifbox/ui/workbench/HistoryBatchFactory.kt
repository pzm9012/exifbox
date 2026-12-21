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
        createdAtEpochMs: Long = 0L,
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
            createdAtEpochMs = createdAtEpochMs,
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
                    restoredAssetIds = batch.restoredAssetIds.mapTo(mutableSetOf()) { newIdByOldId[it] ?: it },
                )
            }
        }
    }

    /**
     * 检查是否存在更新的未撤销批次改过同照片的同字段/同范围。
     * [batches] 按最新在前排列；存在冲突时应阻止先撤销旧批次，避免把后续批次的新值覆盖掉。
     */
    fun blockingNewerBatch(
        batches: List<HistoryBatchSummary>,
        target: HistoryBatchSummary,
    ): HistoryBatchSummary? {
        for (newer in batches) {
            if (newer.batchId == target.batchId) break
            if (newer.reverted) continue
            if (batchesConflict(newer, target)) return newer
        }
        return null
    }

    private fun batchesConflict(
        newer: HistoryBatchSummary,
        older: HistoryBatchSummary,
    ): Boolean {
        val newerIds = newer.pendingRestoreSnapshots.mapTo(HashSet()) { it.asset.id }
        for (snap in older.pendingRestoreSnapshots) {
            val assetId = snap.asset.id
            if (assetId !in newerIds) continue

            val olderScopes = older.restoreScopes[assetId]
            val newerScopes = newer.restoreScopes[assetId]
            // 任一方未动任何元数据（例如仅重命名）则不构成字段覆盖冲突
            if ((olderScopes != null && olderScopes.isEmpty()) ||
                (newerScopes != null && newerScopes.isEmpty())
            ) {
                continue
            }

            val olderTags = older.restoreTags[assetId]
            val newerTags = newer.restoreTags[assetId]
            val overlapped = if (olderTags != null && newerTags != null) {
                olderTags.any { it in newerTags }
            } else {
                // 全量隐私清理或缺少精确标签集合时，按字段分组交集保守判定
                olderScopes == null || newerScopes == null || olderScopes.any { it in newerScopes }
            }
            if (overlapped) return true
        }
        return false
    }

    /** 快照 bundle（asset 可能已换成重命名后的 URI）与写入前的原始 asset id（用于查补丁）。 */
    private data class Entry(
        val snapshot: PhotoMetadataBundle,
        val originalAssetId: String,
    )
}
