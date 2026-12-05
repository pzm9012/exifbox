package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.currentUtcOffsetMinutes
import kotlin.math.abs
import kotlin.math.roundToInt

data class HistoryBatchSummary(
    val batchId: String,
    val title: String,
    val timestampLabel: String,
    val photoCount: Int,
    val reverted: Boolean,
    val snapshots: List<PhotoMetadataBundle>,
    /** 可选小字标签（例如「克隆」），用于历史页区分操作类型。 */
    val badgeLabel: String? = null,
)

/** 隐私清理弹窗的默认勾选（仅定位）；换照片与撤销后据此复位。 */
val DEFAULT_PRIVACY_OPTIONS: Set<PrivacyCleanOption> = setOf(PrivacyCleanOption.LOCATION)

data class PendingEditSnapshot(
    val pendingPatch: MetadataPatch = MetadataPatch(),
    val batchTimePlan: BatchTimePlan? = null,
    val batchTimeRetryTargets: Map<String, String> = emptyMap(),
)

data class WorkbenchUiState(
    val selectedBundles: List<PhotoMetadataBundle> = emptyList(),
    val pendingPatch: MetadataPatch = MetadataPatch(),
    val batchTimePlan: BatchTimePlan? = null,
    val batchTimeRetryTargets: Map<String, String> = emptyMap(),
    val undoStack: List<PendingEditSnapshot> = emptyList(),
    val redoStack: List<PendingEditSnapshot> = emptyList(),
    val showTimeSheet: Boolean = false,
    val showLocationDialog: Boolean = false,
    val showArtistDialog: Boolean = false,
    val showSoftwareDialog: Boolean = false,
    val showPrivacySheet: Boolean = false,
    val showSaveSheet: Boolean = false,
    val selectedPrivacyOptions: Set<PrivacyCleanOption> = DEFAULT_PRIVACY_OPTIONS,
    val isProcessing: Boolean = false,
    val cloudDownloadProgress: Float? = null,
    val statusMessage: String? = null,
    val lastSaveResults: List<SaveResult> = emptyList(),
    val historyBatches: List<HistoryBatchSummary> = emptyList(),
) {
    val isBatchMode: Boolean get() = selectedBundles.size > 1
    val primaryBundle: PhotoMetadataBundle? get() = selectedBundles.firstOrNull()
    val canModifyAllOriginals: Boolean
        get() = selectedBundles.isNotEmpty() && selectedBundles.all { it.asset.canModifyOriginal }

    val hasPrivacyPending: Boolean
        get() = pendingPatch.hasPrivacyCleanup()

    val hasPendingChanges: Boolean
        get() = pendingPatch.hasWritableChanges() || batchTimePlan != null

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun editSnapshot(): PendingEditSnapshot {
        return PendingEditSnapshot(
            pendingPatch = pendingPatch,
            batchTimePlan = batchTimePlan,
            batchTimeRetryTargets = batchTimeRetryTargets,
        )
    }

    /** 记录一次可撤销编辑；没有实际改动时不污染撤销栈。 */
    fun applyEdit(next: WorkbenchUiState): WorkbenchUiState {
        val before = editSnapshot()
        if (before == next.editSnapshot()) return next
        return next.copy(
            undoStack = undoStack + before,
            redoStack = emptyList(),
        )
    }

    fun undoEdit(): WorkbenchUiState {
        val target = undoStack.lastOrNull() ?: return this
        return copy(
            pendingPatch = target.pendingPatch,
            batchTimePlan = target.batchTimePlan,
            batchTimeRetryTargets = target.batchTimeRetryTargets,
            undoStack = undoStack.dropLast(1),
            redoStack = redoStack + editSnapshot(),
        )
    }

    fun redoEdit(): WorkbenchUiState {
        val target = redoStack.lastOrNull() ?: return this
        return copy(
            pendingPatch = target.pendingPatch,
            batchTimePlan = target.batchTimePlan,
            batchTimeRetryTargets = target.batchTimeRetryTargets,
            undoStack = undoStack + editSnapshot(),
            redoStack = redoStack.dropLast(1),
        )
    }

    fun privacyPresetLabel(): String? {
        val opts = pendingPatch.effectivePrivacyOptions()
        if (opts.isEmpty()) return null
        if (PrivacyCleanOption.ALL_METADATA in opts) return "全部元数据"
        return buildList {
            if (PrivacyCleanOption.LOCATION in opts) add("位置")
            if (PrivacyCleanOption.TIME in opts) add("时间")
            if (PrivacyCleanOption.DEVICE in opts) add("设备与软件")
        }.joinToString("、")
    }

    /**
     * 「修改原图」被禁用的原因；返回 null 表示允许。
     * 这里覆盖平台能力、来源/格式限制，以及 Android 动态照片全量清理这类写入前就会被拒绝的组合。
     */
    fun inPlaceDisableReason(platformSupportsExifInPlace: Boolean): String? {
        if (selectedBundles.isEmpty()) return "请先选择照片"
        if (!canModifyAllOriginals) {
            return "当前含只读分享来源或不支持原地写的格式，已禁用"
        }
        if (pendingPatch.clearsAllMetadata() &&
            selectedBundles.any { it.asset.isLiveOrMotionPhoto }
        ) {
            return "动态照片清理全部元数据可能影响尾部视频流，请改用存为新图或分项清理"
        }
        if (!platformSupportsExifInPlace) {
            val onlyTimeEdits = batchTimePlan != null || pendingPatch.isTimeOrLocationOnly()
            val hasNonTimeEdits = pendingPatch.hasPrivacyCleanup() ||
                pendingPatch.newArtist != null ||
                pendingPatch.clearArtist ||
                pendingPatch.newSoftware != null ||
                pendingPatch.clearSoftware ||
                pendingPatch.rawTagOverrides.isNotEmpty() ||
                pendingPatch.rawTagRemovals.isNotEmpty()
            if (!onlyTimeEdits || hasNonTimeEdits) {
                return "iOS 仅支持原地修改时间与定位；修改其他 EXIF 或隐私清理请存为新图"
            }
        }
        return null
    }

    fun canModifyOriginalForEdit(platformSupportsExifInPlace: Boolean): Boolean {
        return inPlaceDisableReason(platformSupportsExifInPlace) == null
    }

    fun summaryTitle(): String = when {
        selectedBundles.isEmpty() -> "未选择照片"
        selectedBundles.size == 1 -> selectedBundles.first().asset.fileName
        else -> "已选择 ${selectedBundles.size} 张照片"
    }

    fun displayRenameFileName(): String? {
        val primary = primaryBundle ?: return null
        val effectiveTime = when {
            batchTimePlan != null -> {
                val preview = BatchTimePlanner.compute(batchTimePlan, selectedBundles)
                preview.dateTimes[primary.asset.id]
                    ?: primary.structured.dateTimeOriginal
                    ?: primary.structured.createDate
                    ?: primary.structured.modifyDate
            }
            else -> {
                pendingPatch.newDateTimeOriginal
                    ?: primary.structured.dateTimeOriginal
                    ?: primary.structured.createDate
                    ?: primary.structured.modifyDate
            }
        }
        return ExifDateTimeUtils.buildShootingTimeFileName(
            exifDateTime = effectiveTime,
            originalFileName = primary.asset.fileName,
        )
    }

    fun displayDateTime(): String {
        batchTimePlan?.let { return it.previewLabel() }
        pendingPatch.newDateTimeOriginal?.let { date ->
            return "${formatExifDateTimeReadable(date)} (已修改)"
        }
        val distinctDates = selectedBundles.mapNotNull { it.structured.dateTimeOriginal }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinctDates.isEmpty() -> "无拍摄时间"
            distinctDates.size == 1 -> formatExifDateTimeReadable(distinctDates.first())
            else -> "多个值"
        }
    }

    fun displayTimeDetails(): String? {
        val s = primaryBundle?.structured ?: return null
        if (isBatchMode) {
            return "批量模式：默认同步更新拍摄时间、数字化时间与修改时间"
        }
        val parts = buildList {
            s.createDate?.let { add("数字化时间：${formatExifDateTimeReadable(it)}") }
            s.modifyDate?.let { add("修改时间：${formatExifDateTimeReadable(it)}") }
            // 应用不再编辑时区：展示沿用照片自带的 OffsetTime，缺失时退回设备当前时区
            val displayOffsetMinutes = ExifDateTimeUtils.parseOffsetMinutes(s.offsetTimeOriginal)
                ?: currentUtcOffsetMinutes()
            s.assetCreationEpochMs?.let { epoch ->
                add("相册显示时间：${formatExifDateTimeReadable(ExifDateTimeUtils.formatEpochMillisToDisplay(epoch, displayOffsetMinutes))}")
            }
            s.fileModifiedEpochMs?.let { epoch ->
                add("文件修改时间：${formatExifDateTimeReadable(ExifDateTimeUtils.formatEpochMillisToDisplay(epoch, displayOffsetMinutes))}")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    fun displayLocation(): String {
        if (pendingPatch.clearLocation) return "已标记清除定位"
        if (pendingPatch.newLatitudeWgs84 != null && pendingPatch.newLongitudeWgs84 != null) {
            return "${formatLatLon(pendingPatch.newLatitudeWgs84, pendingPatch.newLongitudeWgs84)} (已修改)"
        }
        val coords = selectedBundles.mapNotNull { b ->
            val lat = b.structured.latitudeWgs84
            val lon = b.structured.longitudeWgs84
            if (lat != null && lon != null) formatLatLon(lat, lon) else null
        }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            coords.isEmpty() -> "无位置信息"
            coords.size == 1 -> coords.first()
            else -> "多个位置"
        }
    }

    fun displayHeaderSpecs(): String {
        val primary = primaryBundle ?: return ""
        val s = primary.structured
        val parts = buildList {
            if (!isBatchMode) {
                if (s.width != null && s.height != null) {
                    add("${s.width}×${s.height}")
                }
                s.fileSizeBytes?.let { add(formatFileSize(it)) }
            } else {
                val totalBytes = selectedBundles.mapNotNull { it.structured.fileSizeBytes }.sum()
                if (totalBytes > 0L) add("共 ${formatFileSize(totalBytes)}")
            }
            when {
                !canModifyAllOriginals -> add("含只读/受限格式 · 仅支持存为新图")
                primary.asset.isLiveOrMotionPhoto -> add("实况/动态照片")
                else -> {
                    val mime = primary.asset.mimeType.substringAfter('/').uppercase()
                    if (mime.isNotBlank()) add(mime)
                }
            }
            if (hasPrivacyPending) add("待隐私清理")
        }
        return parts.joinToString(" · ")
    }

    fun displayCameraSummary(): String {
        if (selectedBundles.isEmpty()) return "选择照片后查看拍摄参数与原始 EXIF"
        val models = selectedBundles.mapNotNull { it.structured.model }.distinct()
        if (models.size > 1) return "多个机型（点击查看单张原始数据）"

        val s = selectedBundles.first().structured
        val device = listOfNotNull(s.make, s.model).distinct().joinToString(" ")
        val summary = listOfNotNull(
            device.takeIf { it.isNotBlank() },
            s.focalLength,
            s.fNumber?.let { "f/${formatAperture(it)}" },
            s.exposureTime?.let { formatExposureTime(it) },
            s.iso?.let { "ISO $it" },
            s.exposureBias,
            s.whiteBalance,
            s.flash,
        ).joinToString(" · ")
        return summary.ifBlank { "无相机与拍摄参数" }
    }

    fun displayCameraDetails(): String? {
        val b = primaryBundle ?: return null
        if (isBatchMode) return null
        return b.structured.lensModel?.let { "镜头：$it" }
    }

    fun displayArtist(): String {
        if (pendingPatch.clearArtist) return "已标记清除"
        pendingPatch.newArtist?.let { return "$it (已修改)" }
        val distinct = selectedBundles.mapNotNull { it.structured.artist?.takeIf(String::isNotBlank) }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinct.isEmpty() -> "未设置"
            distinct.size == 1 && selectedBundles.all { it.structured.artist == distinct.first() } -> distinct.first()
            else -> "多个值"
        }
    }

    fun displaySoftware(): String {
        if (pendingPatch.clearSoftware) return "已标记清除"
        pendingPatch.newSoftware?.let { return "$it (已修改)" }
        val distinct = selectedBundles.mapNotNull { it.structured.software?.takeIf(String::isNotBlank) }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinct.isEmpty() -> "未设置"
            distinct.size == 1 && selectedBundles.all { it.structured.software == distinct.first() } -> distinct.first()
            else -> "多个值"
        }
    }

    private fun formatExifDateTimeReadable(raw: String): String {
        val parts = raw.trim().split(' ', limit = 2)
        if (parts.isEmpty()) return raw
        val datePart = parts[0].replace(':', '-')
        return if (parts.size == 2) "$datePart ${parts[1]}" else datePart
    }

    private fun formatAperture(raw: String): String {
        val v = raw.toDoubleOrNull() ?: return raw
        val rounded = (v * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    }

    private fun formatExposureTime(raw: String): String {
        val v = raw.toDoubleOrNull() ?: return "${raw}s"
        if (v <= 0.0) return "${raw}s"
        return if (v < 1.0) {
            val denom = (1.0 / v).roundToInt().coerceAtLeast(1)
            "1/${denom}s"
        } else {
            val rounded = (v * 10.0).roundToInt() / 10.0
            if (rounded % 1.0 == 0.0) "${rounded.toInt()}s" else "${rounded}s"
        }
    }

    private fun formatLatLon(lat: Double, lon: Double): String {
        val latDir = if (lat >= 0.0) "N" else "S"
        val lonDir = if (lon >= 0.0) "E" else "W"
        return "${formatCoord(abs(lat))}° $latDir, ${formatCoord(abs(lon))}° $lonDir"
    }

    private fun formatCoord(value: Double): String {
        val scaled = (value * 1_000_000.0).roundToInt() / 1_000_000.0
        return scaled.toString()
    }

    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "${bytes} B"
            bytes < 1024L * 1024L -> "${((bytes / 1024.0) * 10.0).roundToInt() / 10.0} KB"
            else -> "${((bytes / (1024.0 * 1024.0)) * 100.0).roundToInt() / 100.0} MB"
        }
    }
}

interface PlatformPhotoPicker {
    suspend fun pickPhotos(): List<PhotoAssetRef>

    /** 系统文件选择器入口；不支持的平台默认回落到照片选择器。 */
    suspend fun pickDocuments(): List<PhotoAssetRef> = pickPhotos()

    /** 是否支持「用其他应用打开」；不支持的平台应隐藏入口而不是留个点不动的菜单项。 */
    val supportsOpenWithOtherApp: Boolean get() = false

    /** 调起系统「用其他应用打开」弹窗查看当前照片。 */
    fun openWithOtherApp(asset: PhotoAssetRef) = Unit
}
