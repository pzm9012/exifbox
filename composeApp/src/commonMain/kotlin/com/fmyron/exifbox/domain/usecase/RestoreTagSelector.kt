package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.RestoreScope

/**
 * 撤销时决定「快照里哪些可写标签要写回去」。
 *
 * 规则单独抽出来是因为两条路径的语义不同，混在一起会悄悄丢恢复项：
 * - 有精确 [touchedRawTags] 时**只**按它过滤：原始 Tag 列表里改/删的 `DateTimeOriginal`、
 *   `GPSLatitude` 这类标签，`touchedRestoreScopes()` 只会记为 [RestoreScope.TAGS]，
 *   再套一层分组过滤会把这些标签误判成「没动过」而不恢复。
 * - 只有全量隐私清理（`touchedRawTags == null`）才退回按 [restoreScopes] 分组过滤，
 *   避免撤销只清理定位的批次时把快照里全部可写标签写回去。
 */
object RestoreTagSelector {

    fun select(
        originalWritable: Map<String, String>,
        restoreScopes: Set<RestoreScope>,
        touchedRawTags: Set<String>?,
    ): Map<String, String> {
        if (touchedRawTags != null) {
            return originalWritable.filterKeys { it in touchedRawTags }
        }
        return originalWritable.filterKeys { tag ->
            when {
                tag in ExifTagCatalog.GPS_TAG_NAMES -> RestoreScope.LOCATION in restoreScopes
                tag in ExifTagCatalog.TIME_TAG_NAMES -> RestoreScope.TIME in restoreScopes
                else -> RestoreScope.TAGS in restoreScopes
            }
        }
    }

    /**
     * 撤销时决定「哪些本批次可能新增的标签要删掉」：
     * - 仅保留快照原有可写映射中不存在、且不属于受保护/不可往返清单的标签；
     * - 若快照读不到定位（`locationReadable == false`），绝不删除任何 GPS 标签；
     * - 有精确 [touchedRawTags] 时直接以它为准，不再叠一层 [restoreScopes] 分组过滤——否则
     *   克隆或原始 Tag 编辑器新增的 `DateTimeDigitized` / `DateTime`（scope 只记为 `TAGS`）会残留。
     */
    fun selectRemovals(
        inspectedTags: Iterable<String>,
        existingWritableKeys: Set<String>,
        protectedTags: Set<String>,
        nonRoundtripTags: Set<String>,
        restoreScopes: Set<RestoreScope>,
        touchedRawTags: Set<String>?,
        locationReadable: Boolean,
    ): List<String> {
        return inspectedTags.filter { tag ->
            if (tag in protectedTags || tag in nonRoundtripTags || tag in existingWritableKeys) {
                return@filter false
            }
            if (tag in ExifTagCatalog.GPS_TAG_NAMES && !locationReadable) {
                return@filter false
            }
            if (touchedRawTags != null) {
                tag in touchedRawTags
            } else {
                when {
                    tag in ExifTagCatalog.GPS_TAG_NAMES -> RestoreScope.LOCATION in restoreScopes
                    tag in ExifTagCatalog.TIME_TAG_NAMES -> RestoreScope.TIME in restoreScopes
                    else -> RestoreScope.TAGS in restoreScopes
                }
            }
        }
    }
}
