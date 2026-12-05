package com.fmyron.exifbox.domain

import com.fmyron.exifbox.domain.usecase.GalleryFolder
import kotlinx.serialization.Serializable

@Serializable
enum class SaveMode {
    MODIFY_ORIGINAL,
    SAVE_AS_NEW,
}

/** 隐私清理多选项。 */
@Serializable
enum class PrivacyCleanOption {
    LOCATION,
    TIME,
    DEVICE,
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
    /** 相册文件夹显示名（Android `BUCKET_DISPLAY_NAME`）。 */
    val bucketName: String? = null,
    /** 相册文件夹 ID（Android `BUCKET_ID`）；同名文件夹靠它区分。 */
    val bucketId: String? = null,
    /** 可读文件路径（Android 物理路径或相对路径，用于克隆页等界面展示）。 */
    val displayPath: String? = null,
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
    val exposureBias: String? = null,
    val whiteBalance: String? = null,
    val flash: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fileSizeBytes: Long? = null,
    val orientation: Int? = null,
    val artist: String? = null,
    val software: String? = null,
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
    /**
     * 读取时是否能可靠判断定位的「有/无」。
     *
     * Android 10+ 在未授予 `ACCESS_MEDIA_LOCATION` 时会从 `MediaStore` 读到的流里剥掉 GPS：
     * 此时 `latitudeWgs84 == null` 只代表「读不到」，不代表「原本没有」。撤销必须区分这两种情况，
     * 否则会把原图还在的定位当成「本次新增」删掉。
     */
    val locationReadable: Boolean = true,
)

/** 撤销时需要恢复的字段分组；由本次实际提交的补丁推导，避免撤销改写没动过的字段。 */
enum class RestoreScope {
    TIME,
    LOCATION,
    TAGS,
}

@Serializable
data class MetadataPatch(
    val newDateTimeOriginal: String? = null,
    val syncAllTimeFields: Boolean = true,
    val renameToShootingTime: Boolean = false,
    val clearLocation: Boolean = false,
    val newLatitudeWgs84: Double? = null,
    val newLongitudeWgs84: Double? = null,
    val newArtist: String? = null,
    val clearArtist: Boolean = false,
    val newSoftware: String? = null,
    val clearSoftware: Boolean = false,
    val privacyOptions: Set<PrivacyCleanOption> = emptySet(),
    val rawTagOverrides: Map<String, String> = emptyMap(),
    val rawTagRemovals: List<String> = emptyList(),
) {
    /** 统一的清理项集合；UI 一律走多选 [PrivacyCleanOption]，不再维护单选预设。 */
    fun effectivePrivacyOptions(): Set<PrivacyCleanOption> = privacyOptions

    fun hasPrivacyCleanup(): Boolean = effectivePrivacyOptions().isNotEmpty()

    fun clearsAllMetadata(): Boolean = PrivacyCleanOption.ALL_METADATA in effectivePrivacyOptions()

    fun clearsLocationMetadata(): Boolean {
        val opts = effectivePrivacyOptions()
        return PrivacyCleanOption.ALL_METADATA in opts || PrivacyCleanOption.LOCATION in opts
    }

    fun clearsTimeMetadata(): Boolean {
        val opts = effectivePrivacyOptions()
        return PrivacyCleanOption.ALL_METADATA in opts || PrivacyCleanOption.TIME in opts
    }

    fun clearsDeviceMetadata(): Boolean {
        val opts = effectivePrivacyOptions()
        return PrivacyCleanOption.ALL_METADATA in opts || PrivacyCleanOption.DEVICE in opts
    }

    /**
     * 判断本次补丁是否仅涉及拍摄时间与定位修改。
     * iOS 端可借此走 PHAssetChangeRequest 零重编码快速路径，完整保留 Live Photo 与 iCloud 状态。
     */
    fun isTimeOrLocationOnly(): Boolean {
        return !hasPrivacyCleanup() &&
            !renameToShootingTime &&
            newArtist == null &&
            !clearArtist &&
            newSoftware == null &&
            !clearSoftware &&
            rawTagOverrides.isEmpty() &&
            rawTagRemovals.isEmpty() &&
            (newDateTimeOriginal != null || clearLocation || (newLatitudeWgs84 != null && newLongitudeWgs84 != null))
    }

    /** 是否包含需要写回图片 EXIF/元数据本体的变更（不含纯文件重命名）。 */
    fun hasMetadataEdits(): Boolean {
        return newDateTimeOriginal != null ||
            clearLocation ||
            (newLatitudeWgs84 != null && newLongitudeWgs84 != null) ||
            newArtist != null ||
            clearArtist ||
            newSoftware != null ||
            clearSoftware ||
            hasPrivacyCleanup() ||
            rawTagOverrides.isNotEmpty() ||
            rawTagRemovals.isNotEmpty()
    }

    /**
     * 是否包含可写入的实际变更（含按拍摄时间重命名）。
     * 用于跳过「时间未匹配且没有其他编辑」的照片，避免空写。
     */
    fun hasWritableChanges(): Boolean = hasMetadataEdits() || renameToShootingTime

    /**
     * 本次补丁实际动到的字段分组，用于「撤销只恢复改过的字段」。
     * 为空表示补丁没有元数据改动（例如只做文件重命名），撤销时不应改写任何标签。
     */
    fun touchedRestoreScopes(): Set<RestoreScope> = buildSet {
        if (newDateTimeOriginal != null || clearsTimeMetadata()) add(RestoreScope.TIME)
        if (clearLocation || (newLatitudeWgs84 != null && newLongitudeWgs84 != null) || clearsLocationMetadata()) {
            add(RestoreScope.LOCATION)
        }
        if (newArtist != null || clearArtist || newSoftware != null || clearSoftware ||
            rawTagOverrides.isNotEmpty() || rawTagRemovals.isNotEmpty() || clearsDeviceMetadata()
        ) {
            add(RestoreScope.TAGS)
        }
    }
}

@Serializable
data class SaveResult(
    val assetId: String,
    val success: Boolean,
    val newAssetId: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    /** 写入成功但有部分操作被跳过（例如重命名失败）时的中文说明，UI 需展示，不能静默。 */
    val warningMessage: String? = null,
)

data class SharedImportEvent(
    val eventId: Long,
    val assets: List<PhotoAssetRef>,
)

interface PlatformGallerySource {
    companion object {
        /** 内置相册每页装载张数；滚到底部继续加载，不再有总量上限。 */
        const val DEFAULT_PAGE_SIZE: Int = 120
    }

    suspend fun hasReadPermission(): Boolean

    /** Android 14+ 仅授予了部分照片/视频访问权限时返回 true。 */
    suspend fun hasPartialReadPermission(): Boolean = false

    suspend fun requestReadPermission(): Boolean

    /**
     * 分页读取相册，按拍摄时间倒序。[bucketId] 不为 null 时只读该文件夹。
     * 返回条数小于 [limit] 即表示到底，调用方据此停止继续加载。
     */
    suspend fun loadGalleryPhotos(
        limit: Int = DEFAULT_PAGE_SIZE,
        offset: Int = 0,
        bucketId: String? = null,
    ): List<PhotoAssetRef>

    /**
     * 相册文件夹清单（含张数）。默认返回空，由 UI 用已加载照片推导；
     * Android 会直接向 MediaStore 查询，保证下拉里列出全部相册而不是只列已加载过的。
     */
    suspend fun loadGalleryFolders(): List<GalleryFolder> = emptyList()

    /** 是否支持跳转系统「应用设置」页，供权限被永久拒绝后手动恢复。 */
    val canOpenAppSettings: Boolean get() = false

    /** 跳转系统「应用设置」页；不支持的平台为空实现。 */
    fun openAppSettings() = Unit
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

    /**
     * 按保存方式申请写权限。
     *
     * 注意 [SaveMode.SAVE_AS_NEW] 也需要：Android 8/9（API 26-28）向 `MediaStore` 插入新图
     * 仍需 `WRITE_EXTERNAL_STORAGE`，只有 API 29+ 才免申请。
     */
    suspend fun requestWritePermission(assets: List<PhotoAssetRef>, mode: SaveMode): Boolean

    suspend fun applyMetadataPatch(
        asset: PhotoAssetRef,
        patch: MetadataPatch,
        mode: SaveMode,
    ): SaveResult

    /**
     * 撤销一次写入。
     *
     * [restoreScopes] 是当初该照片实际动到的字段分组（由 `MetadataPatch.touchedRestoreScopes()` 推导），
     * 只恢复这些字段，不改写用户没编辑过的内容。传 null（兼容旧调用）时按「全部字段」恢复。
     */
    suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
        restoreScopes: Set<RestoreScope>? = null,
    ): SaveResult
}
