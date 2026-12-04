package com.fmyron.exifbox.domain

import kotlinx.serialization.Serializable

@Serializable
enum class SaveMode {
    MODIFY_ORIGINAL,
    SAVE_AS_NEW,
}

@Serializable
enum class PrivacyCleanPreset {
    LOCATION_ONLY,
    TIME_ONLY,
    LOCATION_AND_DEVICE,
    ALL_METADATA,
}

@Serializable
data class PhotoAssetRef(
    val id: String,
    val uriOrPath: String,
    val fileName: String,
    val mimeType: String,
    val canModifyOriginal: Boolean,
    val isLiveOrMotionPhoto: Boolean = false,
    val isCloudAsset: Boolean = false,
)

@Serializable
data class StructuredMetadata(
    val dateTimeOriginal: String? = null,
    val createDate: String? = null,
    val modifyDate: String? = null,
    val offsetTimeOriginal: String? = null,
    val assetCreationEpochMs: Long? = null,
    val fileModifiedEpochMs: Long? = null,
    val latitudeWgs84: Double? = null,
    val longitudeWgs84: Double? = null,
    val make: String? = null,
    val model: String? = null,
    val lensModel: String? = null,
    val focalLength: String? = null,
    val exposureTime: String? = null,
    val fNumber: String? = null,
    val iso: Int? = null,
    val flash: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fileSizeBytes: Long? = null,
    val orientation: Int? = null,
)

@Serializable
data class RawMetadataTag(
    val group: String,
    val key: String,
    val displayValue: String,
    val rawValue: String,
    val isWritable: Boolean,
)

@Serializable
data class PhotoMetadataBundle(
    val asset: PhotoAssetRef,
    val structured: StructuredMetadata,
    val rawTags: List<RawMetadataTag>,
)

@Serializable
data class MetadataPatch(
    val newDateTimeOriginal: String? = null,
    val newOffsetTime: String? = null,
    val syncAllTimeFields: Boolean = true,
    val clearLocation: Boolean = false,
    val newLatitudeWgs84: Double? = null,
    val newLongitudeWgs84: Double? = null,
    val privacyPreset: PrivacyCleanPreset? = null,
    val rawTagOverrides: Map<String, String> = emptyMap(),
    val rawTagRemovals: List<String> = emptyList(),
) {
    /**
     * 判断本次补丁是否仅涉及拍摄时间与定位修改。
     * iOS 端可借此走 PHAssetChangeRequest 零重编码快速路径，完整保留 Live Photo 与 iCloud 状态。
     */
    fun isTimeOrLocationOnly(): Boolean {
        return privacyPreset == null &&
            rawTagOverrides.isEmpty() &&
            rawTagRemovals.isEmpty() &&
            (newDateTimeOriginal != null || clearLocation || (newLatitudeWgs84 != null && newLongitudeWgs84 != null))
    }

    /**
     * 是否包含可写入的实际变更。
     * 用于跳过「时间未匹配且没有其他编辑」的照片，避免空写。
     */
    fun hasWritableChanges(): Boolean {
        return newDateTimeOriginal != null ||
            newOffsetTime != null ||
            clearLocation ||
            (newLatitudeWgs84 != null && newLongitudeWgs84 != null) ||
            privacyPreset != null ||
            rawTagOverrides.isNotEmpty() ||
            rawTagRemovals.isNotEmpty()
    }
}

@Serializable
data class SaveResult(
    val assetId: String,
    val success: Boolean,
    val newAssetId: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
)

data class SharedImportEvent(
    val eventId: Long,
    val assets: List<PhotoAssetRef>,
)

interface PlatformGallerySource {
    suspend fun hasReadPermission(): Boolean

    suspend fun requestReadPermission(): Boolean

    suspend fun loadGalleryPhotos(limit: Int = 500): List<PhotoAssetRef>
}

/**
 * 跨平台照片 EXIF / 时间 / 定位读写抽象接口。
 * 位于 commonMain，分别由 AndroidExifRepository 与 IosExifRepository 实现。
 */
interface PlatformExifRepository {
    /**
     * 是否支持原地写回「非时间/定位」字段。
     * Android 依赖 `ExifInterface` 可写任意支持的 EXIF；iOS 受 PhotoKit 限制只能原地改时间与定位。
     */
    val supportsInPlaceExifEdit: Boolean

    suspend fun readMetadata(
        asset: PhotoAssetRef,
        onCloudDownloadProgress: ((Float) -> Unit)? = null,
    ): PhotoMetadataBundle

    suspend fun requestWritePermission(assets: List<PhotoAssetRef>): Boolean

    suspend fun applyMetadataPatch(
        asset: PhotoAssetRef,
        patch: MetadataPatch,
        mode: SaveMode,
    ): SaveResult

    suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
    ): SaveResult
}
