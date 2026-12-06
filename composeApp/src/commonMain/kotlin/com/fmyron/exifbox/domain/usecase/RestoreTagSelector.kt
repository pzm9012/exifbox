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
}
