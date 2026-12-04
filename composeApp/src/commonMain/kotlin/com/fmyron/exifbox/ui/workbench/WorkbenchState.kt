package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PrivacyCleanPreset
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import kotlin.math.roundToInt

data class HistoryBatchSummary(
    val batchId: String,
    val title: String,
    val timestampLabel: String,
    val photoCount: Int,
    val reverted: Boolean,
    val snapshots: List<PhotoMetadataBundle>,
)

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
    val showPrivacySheet: Boolean = false,
    val showSaveSheet: Boolean = false,
    val selectedPrivacyPreset: PrivacyCleanPreset = PrivacyCleanPreset.LOCATION_ONLY,
    val selectedSaveMode: SaveMode = SaveMode.MODIFY_ORIGINAL,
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
        get() = pendingPatch.privacyPreset != null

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

    fun privacyPresetLabel(): String? = when (pendingPatch.privacyPreset) {
        PrivacyCleanPreset.LOCATION_ONLY -> "仅清理位置"
        PrivacyCleanPreset.TIME_ONLY -> "仅清理时间"
        PrivacyCleanPreset.LOCATION_AND_DEVICE -> "位置 + 设备信息"
        PrivacyCleanPreset.ALL_METADATA -> "全部元数据"
        null -> null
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
        if (pendingPatch.privacyPreset == PrivacyCleanPreset.ALL_METADATA &&
            selectedBundles.any { it.asset.isLiveOrMotionPhoto }
        ) {
            return "动态照片清理全部元数据可能影响尾部视频流，请改用存为新图或分项清理"
        }
        if (!platformSupportsExifInPlace) {
            val onlyTimeEdits = batchTimePlan != null || pendingPatch.isTimeOrLocationOnly()
            val hasNonTimeEdits = pendingPatch.privacyPreset != null ||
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

    fun displayDateTime(): String {
        batchTimePlan?.let { return it.previewLabel() }
        pendingPatch.newDateTimeOriginal?.let { date ->
            val offset = pendingPatch.newOffsetTime ?: primaryBundle?.structured?.offsetTimeOriginal
            val suffix = offset?.let { " $it" }.orEmpty()
            return "$date$suffix (已修改)"
        }
        val distinctDates = selectedBundles.mapNotNull { it.structured.dateTimeOriginal }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinctDates.isEmpty() -> "无拍摄时间"
            distinctDates.size == 1 -> {
                val offset = selectedBundles.firstOrNull()?.structured?.offsetTimeOriginal
                if (!offset.isNullOrBlank()) "${distinctDates.first()} $offset" else distinctDates.first()
            }
            else -> "多个值"
        }
    }

    fun displayTimeDetails(): String? {
        val s = primaryBundle?.structured ?: return null
        if (isBatchMode) {
            return "批量模式：默认同步更新 DateTimeOriginal / CreateDate / ModifyDate 及 OffsetTime"
        }
        val parts = buildList {
            s.createDate?.let { add("CreateDate $it") }
            s.modifyDate?.let { add("ModifyDate $it") }
            s.assetCreationEpochMs?.let { epoch ->
                val mins = ExifDateTimeUtils.parseOffsetMinutes(
                    pendingPatch.newOffsetTime ?: s.offsetTimeOriginal,
                ) ?: 8 * 60
                add("相册显示 ${ExifDateTimeUtils.formatEpochMillisToDisplay(epoch, mins)}")
            }
            s.fileModifiedEpochMs?.let { epoch ->
                val mins = ExifDateTimeUtils.parseOffsetMinutes(
                    pendingPatch.newOffsetTime ?: s.offsetTimeOriginal,
                ) ?: 8 * 60
                add("文件修改 ${ExifDateTimeUtils.formatEpochMillisToDisplay(epoch, mins)}")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    fun displayLocation(): String {
        if (pendingPatch.clearLocation) return "已标记清除定位"
        if (pendingPatch.newLatitudeWgs84 != null && pendingPatch.newLongitudeWgs84 != null) {
            return "${formatCoord(pendingPatch.newLatitudeWgs84)}, ${formatCoord(pendingPatch.newLongitudeWgs84)} (已修改)"
        }
        val coords = selectedBundles.mapNotNull { b ->
            val lat = b.structured.latitudeWgs84
            val lon = b.structured.longitudeWgs84
            if (lat != null && lon != null) "${formatCoord(lat)}, ${formatCoord(lon)}" else null
        }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            coords.isEmpty() -> "无位置信息"
            coords.size == 1 -> coords.first()
            else -> "多个位置"
        }
    }

    fun displayCameraSummary(): String {
        val models = selectedBundles.mapNotNull { it.structured.model }.distinct()
        return when {
            selectedBundles.isEmpty() -> "选择照片后查看拍摄参数与原始 EXIF"
            models.isEmpty() -> "无相机信息"
            models.size == 1 -> {
                val s = selectedBundles.first().structured
                val device = listOfNotNull(s.make, s.model).distinct().joinToString(" ")
                listOfNotNull(
                    device.takeIf { it.isNotBlank() },
                    s.fNumber?.let { "f/$it" },
                    s.exposureTime?.let { "${it}s" },
                    s.iso?.let { "ISO $it" },
                ).joinToString(" · ")
            }
            else -> "多个机型（点击查看单张原始数据）"
        }
    }

    fun displayCameraDetails(): String? {
        val b = primaryBundle ?: return null
        if (isBatchMode) return null
        val s = b.structured
        val lines = buildList {
            s.lensModel?.let { add("镜头：$it") }
            val optical = listOfNotNull(
                s.focalLength?.let { "焦距 $it" },
                s.flash,
            ).joinToString(" · ")
            if (optical.isNotBlank()) add(optical)

            val fileSpecs = listOfNotNull(
                if (s.width != null && s.height != null) "${s.width}×${s.height}" else null,
                b.asset.mimeType.substringAfter('/').uppercase(),
                s.fileSizeBytes?.let { formatFileSize(it) },
                if (b.asset.isLiveOrMotionPhoto) "含实况/动态数据" else null,
            ).joinToString(" · ")
            if (fileSpecs.isNotBlank()) add(fileSpecs)
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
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
}
