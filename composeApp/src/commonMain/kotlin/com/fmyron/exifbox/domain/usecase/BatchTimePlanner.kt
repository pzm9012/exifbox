package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.i18n.appStrings

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoMetadataBundle

/**
 * 批量时间编辑的四种策略。
 */
enum class BatchTimeMode {
    /** 统一设置基准时间（单张编辑也走这个模式）。 */
    UNIFORM,

    /** 在当前拍摄时间上加减固定秒数。 */
    OFFSET,

    /** 以基准时间起，按选中顺序每张递增固定秒数。 */
    SEQUENTIAL,

    /** 从文件名（相机/截屏/微信时间戳）逐张提取。 */
    FROM_FILENAME,
}

/**
 * 批量时间规则。由时间选择弹窗产出，保存时逐张换算为 `MetadataPatch`。
 */
data class BatchTimePlan(
    val mode: BatchTimeMode,
    val baseDateTime: String? = null,
    val offsetSeconds: Long = 0L,
    val stepSeconds: Int = 1,
    /**
     * 文件名只带毫秒时间戳时用于还原墙钟时间的时区偏移（分钟）。
     * 应用不提供时区编辑能力，保存时一律由 [currentUtcOffsetMinutes] 取设备当前时区。
     */
    val filenameOffsetMinutes: Int = currentUtcOffsetMinutes(),
) {
    /** 展示在时间卡片上的规则摘要。 */
    fun previewLabel(): String = when (mode) {
        BatchTimeMode.UNIFORM -> appStrings().batchPlanUniformPreview(baseDateTime)
        BatchTimeMode.OFFSET -> appStrings().batchPlanOffsetPreview(BatchTimePlanner.formatOffsetSeconds(offsetSeconds))
        BatchTimeMode.SEQUENTIAL -> appStrings().batchPlanSequentialPreview(baseDateTime, stepSeconds)
        BatchTimeMode.FROM_FILENAME -> appStrings().batchPlanFilenamePreview
    }

    /**
     * 把计划算出的时间合并进既有 patch。
     * - 未算出时间（文件名不匹配/缺少原时间）时原样返回，保留定位、隐私与 Tag 等其他编辑；
     * - 保留用户在工作台设置的 `syncAllTimeFields`，不强行覆写其他时间字段。
     */
    fun mergeInto(basePatch: MetadataPatch, plannedDateTime: String?): MetadataPatch {
        if (plannedDateTime == null) return basePatch
        return basePatch.copy(newDateTimeOriginal = plannedDateTime)
    }
}

data class BatchTimePlanResult(
    val dateTimes: Map<String, String>,
    val skippedAssetIds: List<String>,
) {
    val appliedCount: Int get() = dateTimes.size

    val skippedCount: Int get() = skippedAssetIds.size
}

/**
 * 把 [BatchTimePlan] 展开为「照片 ID -> 新拍摄时间」。
 * 失败（缺少原时间、文件名无法匹配）的照片放进 [BatchTimePlanResult.skippedAssetIds]，
 * 由调用方在保存结果里汇总，不阻断其余照片。
 */
object BatchTimePlanner {

    /** 时间弹窗重新打开时应恢复的模式；单张照片不支持「按序递增」。 */
    fun initialModeFor(plan: BatchTimePlan?, isBatchMode: Boolean): BatchTimeMode {
        val planned = plan?.mode ?: BatchTimeMode.UNIFORM
        return if (!isBatchMode && planned == BatchTimeMode.SEQUENTIAL) BatchTimeMode.UNIFORM else planned
    }

    /**
     * 按序递增部分失败后的重试映射：冻结失败项原本算出的目标时间，
     * 避免只对失败项重新计算时序号从 0 回退、与已成功的照片撞时间。
     */
    fun retryTargetsFor(
        plan: BatchTimePlan,
        result: BatchTimePlanResult,
        failedAssetIds: Collection<String>,
    ): Map<String, String> {
        if (plan.mode != BatchTimeMode.SEQUENTIAL) return emptyMap()
        return failedAssetIds.mapNotNull { id ->
            result.dateTimes[id]?.let { id to it }
        }.toMap()
    }

    fun compute(plan: BatchTimePlan, bundles: List<PhotoMetadataBundle>): BatchTimePlanResult {
        if (bundles.isEmpty()) {
            return BatchTimePlanResult(emptyMap(), emptyList())
        }

        val dateTimes = LinkedHashMap<String, String>()
        val skipped = mutableListOf<String>()

        when (plan.mode) {
            BatchTimeMode.UNIFORM -> {
                val base = plan.baseDateTime?.let(ExifDateTimeUtils::parse)?.let(ExifDateTimeUtils::format)
                bundles.forEach { bundle ->
                    if (base != null) {
                        dateTimes[bundle.asset.id] = base
                    } else {
                        skipped += bundle.asset.id
                    }
                }
            }

            BatchTimeMode.OFFSET -> bundles.forEach { bundle ->
                val shifted = ExifDateTimeUtils.addSeconds(
                    bundle.structured.dateTimeOriginal,
                    plan.offsetSeconds,
                )
                if (shifted != null) dateTimes[bundle.asset.id] = shifted else skipped += bundle.asset.id
            }

            BatchTimeMode.SEQUENTIAL -> {
                val baseParts = plan.baseDateTime?.let(ExifDateTimeUtils::parse)
                val base = baseParts?.let(ExifDateTimeUtils::format)
                val step = plan.stepSeconds.coerceAtLeast(0)
                if (base == null) {
                    bundles.forEach { skipped += it.asset.id }
                } else {
                    bundles.forEachIndexed { index, bundle ->
                        val shifted = ExifDateTimeUtils.addSeconds(base, index.toLong() * step)
                        if (shifted != null) dateTimes[bundle.asset.id] = shifted else skipped += bundle.asset.id
                    }
                }
            }

            BatchTimeMode.FROM_FILENAME -> bundles.forEach { bundle ->
                val parsed = FilenameTimeParser.extractExifDateTimeOrWechat(
                    fileName = bundle.asset.fileName,
                    offsetMinutes = plan.filenameOffsetMinutes,
                )
                if (parsed != null) dateTimes[bundle.asset.id] = parsed else skipped += bundle.asset.id
            }
        }

        return BatchTimePlanResult(dateTimes = dateTimes, skippedAssetIds = skipped)
    }

    /** 把秒数格式化成 `+1天 02:03:04` / `-00:30:00` 形式，供卡片与状态栏展示。 */
    fun formatOffsetSeconds(seconds: Long): String {
        val sign = if (seconds < 0) "-" else "+"
        val abs = if (seconds < 0) -seconds else seconds
        val days = abs / 86400
        val hours = (abs % 86400) / 3600
        val minutes = (abs % 3600) / 60
        val secs = abs % 60
        val clock = "${hours.toString().padStart(2, '0')}:" +
            "${minutes.toString().padStart(2, '0')}:" +
            secs.toString().padStart(2, '0')
        return if (days > 0) appStrings().formatOffsetDays(sign, days, clock) else "$sign$clock"
    }
}
