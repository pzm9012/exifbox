package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoMetadataBundle

/** 单张照片与其待写入补丁。 */
data class PlannedWrite(
    val bundle: PhotoMetadataBundle,
    val patch: MetadataPatch,
)

/**
 * 保存前的逐张写入计划：完全没有变更的照片进 [SavePlan.skipped]，不进入写回队列。
 */
data class SavePlan(
    val writes: List<PlannedWrite>,
    val skipped: List<PhotoMetadataBundle>,
)

/**
 * 保存编排的纯逻辑部分：由「选区 + 基础补丁 + 时间计划 + 重试目标」推导逐张写回队列。
 * UI 层只负责执行写回与拼装提示文案，保证跳过/失败保留/重试冻结语义可被 commonTest 覆盖。
 */
object SavePlanner {

    /**
     * 逐张组装补丁：
     * - 优先使用冻结的重试目标时间，否则取时间计划算出的时间；
     * - 时间未匹配的照片仍保留定位、隐私、Tag 等其他编辑；
     * - 没有任何可写变更的照片进 skipped。
     */
    fun buildPlan(
        selectedBundles: List<PhotoMetadataBundle>,
        basePatch: MetadataPatch,
        batchTimePlan: BatchTimePlan?,
        planResult: BatchTimePlanResult?,
        retryTargets: Map<String, String>,
    ): SavePlan {
        val writes = mutableListOf<PlannedWrite>()
        val skipped = mutableListOf<PhotoMetadataBundle>()
        // 整批共用已过滤的标签。清理时间时，逐张计划和冻结的重试时间都不能重新写入。
        val batchPatch = basePatch.withPrivacyCleanupPriority()
        val clearTime = batchPatch.clearsTimeMetadata()
        selectedBundles.forEach { bundle ->
            val plannedTime = retryTargets[bundle.asset.id]
                ?: planResult?.dateTimes?.get(bundle.asset.id)
            val patch = when {
                clearTime -> batchPatch
                batchTimePlan != null -> batchTimePlan.mergeInto(batchPatch, plannedTime)
                plannedTime != null -> batchPatch.copy(newDateTimeOriginal = plannedTime)
                else -> batchPatch
            }
            if (patch.hasWritableChanges()) {
                writes += PlannedWrite(bundle, patch)
            } else {
                skipped += bundle
            }
        }
        return SavePlan(writes = writes, skipped = skipped)
    }

    private fun MetadataPatch.withPrivacyCleanupPriority(): MetadataPatch {
        if (!hasPrivacyCleanup()) return this
        val location = clearsLocationMetadata()
        val time = clearsTimeMetadata()
        val device = clearsDeviceMetadata()
        val filteredOverrides = if (clearsAllMetadata() || rawTagOverrides.isEmpty()) {
            emptyMap()
        } else {
            val blockedTags = buildSet {
                // 原始 XMP 整块覆盖可能把任何已清理的分组写回来。
                add("Xmp")
                if (location) addAll(ExifTagCatalog.GPS_TAG_NAMES + XmpCleanCatalog.LOCATION)
                if (time) addAll(ExifTagCatalog.TIME_TAG_NAMES + XmpCleanCatalog.TIME)
                if (device) addAll(ExifTagCatalog.DEVICE_TAG_NAMES + XmpCleanCatalog.DEVICE)
            }.mapTo(mutableSetOf()) { it.lowercase() }
            rawTagOverrides.filterKeys { it.substringAfterLast(':').lowercase() !in blockedTags }
        }
        return copy(
            newDateTimeOriginal = newDateTimeOriginal.takeUnless { time },
            syncAllTimeFields = syncAllTimeFields && !time,
            renameToShootingTime = renameToShootingTime && !time,
            newLatitudeWgs84 = newLatitudeWgs84.takeUnless { location },
            newLongitudeWgs84 = newLongitudeWgs84.takeUnless { location },
            newArtist = newArtist.takeUnless { device },
            newSoftware = newSoftware.takeUnless { device },
            rawTagOverrides = filteredOverrides,
        )
    }

    /**
     * 按序递增部分失败时冻结失败项的目标时间，重试不会从 0 重新编号而与已成功照片撞时间；
     * 已有冻结目标时维持不变。
     */
    fun nextRetryTargets(
        batchTimePlan: BatchTimePlan?,
        planResult: BatchTimePlanResult?,
        retryTargets: Map<String, String>,
        failedAssetIds: List<String>,
    ): Map<String, String> {
        if (failedAssetIds.isEmpty()) return emptyMap()
        if (retryTargets.isNotEmpty()) {
            val failedSet = failedAssetIds.toSet()
            return retryTargets.filterKeys { it in failedSet }
        }
        if (batchTimePlan == null || planResult == null) return emptyMap()
        return BatchTimePlanner.retryTargetsFor(
            plan = batchTimePlan,
            result = planResult,
            failedAssetIds = failedAssetIds,
        )
    }
}
