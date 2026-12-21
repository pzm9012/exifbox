package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.i18n.appStrings
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.RestoreScope
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import com.fmyron.exifbox.domain.usecase.LatLonFormat
import com.fmyron.exifbox.domain.usecase.currentUtcOffsetMinutes
import com.fmyron.exifbox.platform.isAndroidPlatform
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class HistoryBatchSummary(
    val batchId: String,
    val title: String,
    val timestampLabel: String,
    /** 批次创建时的 UTC 毫秒时间戳，用于 30 天自动清理与排序；旧记录为 0。 */
    val createdAtEpochMs: Long = 0L,
    val photoCount: Int,
    val reverted: Boolean,
    val snapshots: List<PhotoMetadataBundle>,
    /** 存在不可往返/只读或无权限字段未能完全复原时置为 true。 */
    val partiallyReverted: Boolean = false,
    /** 可选小字标签（例如「克隆」），用于历史页区分操作类型。 */
    val badgeLabel: String? = null,
    /**
     * 每张照片本次实际动到的字段分组。撤销时只恢复这些字段，避免把用户没编辑过的
     * 相册日期/定位一并改回去；旧批次没有该信息时按「全部字段」恢复。
     */
    val restoreScopes: Map<String, Set<RestoreScope>> = emptyMap(),
    /**
     * 每张照片本次**真正写过的原始标签名**。非空时撤销只回写这些键；
     * 值为 null（隐私清理类补丁）或缺失（旧批次）时按快照全部可写标签恢复。
     */
    val restoreTags: Map<String, Set<String>?> = emptyMap(),
    /** 已完成撤销的照片。旧记录默认为空，重试只处理剩余照片。 */
    val restoredAssetIds: Set<String> = emptySet(),
) {
    val pendingRestoreSnapshots: List<PhotoMetadataBundle>
        get() = snapshots.filterNot { it.asset.id in restoredAssetIds }
}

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
    /**
     * 历史持久化/读取相关的提示（读取失败、坏文件已隔离、落盘失败、撤销结果）。
     * 与 [statusMessage] 分开：历史页看不到编辑页那条状态栏，历史相关的问题必须显示在历史页。
     */
    val historyNotice: String? = null,
    val historyBatches: List<HistoryBatchSummary> = emptyList(),
) {
    val isBatchMode: Boolean get() = selectedBundles.size > 1
    val primaryBundle: PhotoMetadataBundle? get() = selectedBundles.firstOrNull()
    /**
     * 仅单图选中且为动态照片 / Live Photo 时，在编辑页底部展示「导出为静态照片」独立操作。
     * 与平台仓储的拒绝条件一致：RAW 一律不可导出；Android 不能写 HEIC，故 HEIC 动态照片也不可导出；
     * iOS 的 Live Photo 允许 HEIC，必须保留入口。
     */
    val canExportStaticPhoto: Boolean
        get() {
            val asset = primaryBundle?.asset ?: return false
            if (isBatchMode || !asset.isLiveOrMotionPhoto) return false
            if (ImageFormatCatalog.isRawFormat(asset.mimeType, asset.fileName)) return false
            return !(isAndroidPlatform && ImageFormatCatalog.isHeicFormat(asset.mimeType, asset.fileName))
        }
    val canModifyAllOriginals: Boolean
        get() = selectedBundles.isNotEmpty() && selectedBundles.all { it.asset.canModifyOriginal }

    val hasPrivacyPending: Boolean
        get() = pendingPatch.hasPrivacyCleanup()

    val hasPendingChanges: Boolean
        get() = pendingPatch.hasWritableChanges() || batchTimePlan != null || batchTimeRetryTargets.isNotEmpty()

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

    /**
     * 「修改原图」被禁用的原因；返回 null 表示允许。
     * 这里覆盖平台能力、来源/格式限制，以及 Android 动态照片全量清理这类写入前就会被拒绝的组合。
     */
    fun inPlaceDisableReason(platformSupportsExifInPlace: Boolean): String? {
        val s = appStrings()
        if (selectedBundles.isEmpty()) return s.inPlaceNoPhotosReason
        if (!canModifyAllOriginals) {
            return s.inPlaceReadOnlyReason
        }
        if (pendingPatch.clearsAllMetadata() &&
            selectedBundles.any { it.asset.isLiveOrMotionPhoto }
        ) {
            return s.inPlaceMotionPhotoAllClearReason
        }
        if (!platformSupportsExifInPlace) {
            val onlyTimeEdits = batchTimePlan != null ||
                batchTimeRetryTargets.isNotEmpty() ||
                pendingPatch.isTimeOrLocationOnly()
            // 「存在时间/定位之外的编辑」直接由契约原语推导，
            // 与 MetadataPatch.isTimeOrLocationOnly 保持单一事实源，不再逐字段重复枚举。
            val hasNonTimeEdits = pendingPatch.hasMetadataEdits() && !pendingPatch.isTimeOrLocationOnly()
            if (!onlyTimeEdits || hasNonTimeEdits) {
                return s.inPlaceIosLimitedReason
            }
        }
        return null
    }

    fun canModifyOriginalForEdit(platformSupportsExifInPlace: Boolean): Boolean {
        return inPlaceDisableReason(platformSupportsExifInPlace) == null
    }

    fun summaryTitle(): String = when {
        selectedBundles.isEmpty() -> appStrings().summaryNoPhotoSelected
        selectedBundles.size == 1 -> selectedBundles.first().asset.fileName
        else -> appStrings().summarySelectedCount(selectedBundles.size)
    }

    fun displayRenameFileName(): String? {
        val primary = primaryBundle ?: return null
        val effectiveTime = when {
            batchTimePlan != null -> {
                val preview = BatchTimePlanner.compute(batchTimePlan, selectedBundles)
                ExifDateTimeUtils.pickCaptureTime(
                    explicit = preview.dateTimes[primary.asset.id],
                    dateTimeOriginal = primary.structured.dateTimeOriginal,
                    digitized = primary.structured.createDate,
                    modify = primary.structured.modifyDate,
                )
            }
            else -> ExifDateTimeUtils.pickCaptureTime(
                explicit = pendingPatch.newDateTimeOriginal,
                dateTimeOriginal = primary.structured.dateTimeOriginal,
                digitized = primary.structured.createDate,
                modify = primary.structured.modifyDate,
            )
        }
        return ExifDateTimeUtils.buildShootingTimeFileName(
            exifDateTime = effectiveTime,
            originalFileName = primary.asset.fileName,
        )
    }

    fun displayDateTime(): String {
        batchTimePlan?.let { return it.previewLabel() }
        pendingPatch.newDateTimeOriginal?.let { date ->
            return appStrings().modifiedSuffix(formatExifDateTimeReadable(date))
        }
        if (batchTimeRetryTargets.isNotEmpty()) {
            val activeFrozen = selectedBundles.mapNotNull { batchTimeRetryTargets[it.asset.id] }
            if (selectedBundles.size == 1 && activeFrozen.size == 1) {
                return appStrings().modifiedSuffix(formatExifDateTimeReadable(activeFrozen.first()))
            }
            if (activeFrozen.isNotEmpty()) {
                return appStrings().batchTimeRetryCountPreview(activeFrozen.size)
            }
        }
        val distinctDates = selectedBundles
            .mapNotNull { it.structured.displayDateTimeOriginal ?: it.structured.dateTimeOriginal }
            .distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinctDates.isEmpty() -> appStrings().noCaptureTime
            distinctDates.size == 1 -> formatExifDateTimeReadable(distinctDates.first())
            else -> appStrings().multipleValues
        }
    }

    fun displayTimeDetails(): String? {
        val s = primaryBundle?.structured ?: return null
        if (isBatchMode) {
            return appStrings().batchTimeDefaultHint
        }
        val str = appStrings()
        val parts = buildList {
            s.createDate?.let { add(str.digitizedTimeDetail(formatExifDateTimeReadable(it))) }
            s.modifyDate?.let { add(str.modifyTimeDetail(formatExifDateTimeReadable(it))) }
            // 应用不再编辑时区：展示沿用照片自带的 OffsetTime，缺失时退回设备当前时区
            val displayOffsetMinutes = ExifDateTimeUtils.parseOffsetMinutes(s.offsetTimeOriginal)
                ?: currentUtcOffsetMinutes()
            s.assetCreationEpochMs?.let { epoch ->
                add(str.albumTimeDetail(formatExifDateTimeReadable(ExifDateTimeUtils.formatEpochMillisToDisplay(epoch, displayOffsetMinutes))))
            }
            s.fileModifiedEpochMs?.let { epoch ->
                add(str.fileModifiedTimeDetail(formatExifDateTimeReadable(ExifDateTimeUtils.formatEpochMillisToDisplay(epoch, displayOffsetMinutes))))
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    fun displayLocation(): String {
        val s = appStrings()
        if (pendingPatch.clearLocation) return s.locationMarkedClear
        if (pendingPatch.newLatitudeWgs84 != null && pendingPatch.newLongitudeWgs84 != null) {
            return s.modifiedSuffix(
                LatLonFormat.format(pendingPatch.newLatitudeWgs84, pendingPatch.newLongitudeWgs84),
            )
        }
        val coords = selectedBundles.mapNotNull { b ->
            val lat = b.structured.latitudeWgs84
            val lon = b.structured.longitudeWgs84
            if (lat != null && lon != null) LatLonFormat.format(lat, lon) else null
        }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            coords.isEmpty() -> s.noLocationInfo
            coords.size == 1 -> coords.first()
            else -> s.multipleLocations
        }
    }

    fun displayHeaderSpecs(): String {
        val primary = primaryBundle ?: return ""
        val s = primary.structured
        val str = appStrings()
        val parts = buildList {
            if (!isBatchMode) {
                if (s.width != null && s.height != null) {
                    add("${s.width}×${s.height}")
                }
                s.fileSizeBytes?.let { add(formatFileSize(it)) }
            } else {
                val totalBytes = selectedBundles.mapNotNull { it.structured.fileSizeBytes }.sum()
                if (totalBytes > 0L) add(str.totalSizeLabel(formatFileSize(totalBytes)))
            }
            when {
                !canModifyAllOriginals -> add(str.readOnlyLimitedBadge)
                primary.asset.isLiveOrMotionPhoto -> add(str.liveOrMotionPhotoBadge)
                else -> {
                    val mime = primary.asset.mimeType.substringAfter('/').uppercase()
                    if (mime.isNotBlank()) add(mime)
                }
            }
            if (hasPrivacyPending) add(str.pendingPrivacyCleanBadge)
        }
        return parts.joinToString(" · ")
    }

    fun displayCameraSummary(): String {
        val str = appStrings()
        if (selectedBundles.isEmpty()) return str.cameraSelectPhotoHint
        val models = selectedBundles.mapNotNull { it.structured.model }.distinct()
        if (models.size > 1) return str.multipleCamerasSummary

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
        return summary.ifBlank { str.noCameraParams }
    }

    fun displayCameraDetails(): String? {
        val b = primaryBundle ?: return null
        if (isBatchMode) return null
        return b.structured.lensModel?.let { appStrings().lensDetail(it) }
    }

    fun displayArtist(): String {
        val str = appStrings()
        if (pendingPatch.clearArtist) return str.markedForClear
        pendingPatch.newArtist?.let { return str.modifiedSuffix(it) }
        val distinct = selectedBundles.mapNotNull { it.structured.artist?.takeIf(String::isNotBlank) }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinct.isEmpty() -> str.unset
            distinct.size == 1 && selectedBundles.all { it.structured.artist == distinct.first() } -> distinct.first()
            else -> str.multipleValues
        }
    }

    fun displaySoftware(): String {
        val str = appStrings()
        if (pendingPatch.clearSoftware) return str.markedForClear
        pendingPatch.newSoftware?.let { return str.modifiedSuffix(it) }
        val distinct = selectedBundles.mapNotNull { it.structured.software?.takeIf(String::isNotBlank) }.distinct()
        return when {
            selectedBundles.isEmpty() -> "--"
            distinct.isEmpty() -> str.unset
            distinct.size == 1 && selectedBundles.all { it.structured.software == distinct.first() } -> distinct.first()
            else -> str.multipleValues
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
