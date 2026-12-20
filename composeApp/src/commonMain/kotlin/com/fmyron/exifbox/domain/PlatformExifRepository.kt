package com.fmyron.exifbox.domain

import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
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
    /** 相册文件夹显示名（Android `BUCKET_DISPLAY_NAME`）。 */
    val bucketName: String? = null,
    /** 相册文件夹 ID（Android `BUCKET_ID`）；同名文件夹靠它区分。 */
    val bucketId: String? = null,
    /** 可读文件路径（Android 物理路径或相对路径，用于克隆页等界面展示）。 */
    val displayPath: String? = null,
) {
    /**
     * 跟随写入后可能变化的新地址（SAF `renameDocument` 会换 URI）。
     * 无变化或拿不到新地址时返回自身，调用方不必判空。
     */
    fun withRenamedUri(newAssetId: String?): PhotoAssetRef {
        val renamed = newAssetId?.takeIf { it.isNotBlank() && it != uriOrPath } ?: return this
        return copy(id = renamed, uriOrPath = renamed)
    }
}

@Serializable
data class StructuredMetadata(
    val dateTimeOriginal: String? = null,
    /**
     * 展示层拍摄时间，读取时由平台仓储算出，可能与 [dateTimeOriginal] 不同。
     *
     * iOS 原地改时间只写相册 `PHAsset.creationDate`、不改文件 EXIF：文件本来没有
     * `DateTimeOriginal`、或文件时间与相册日期不一致时，用相册日期派生本字段，避免主界面
     * 显示「无拍摄时间」或旧时间。[dateTimeOriginal] 仍是文件 EXIF 原值，写入与撤销一律以它为准；
     * 为 null 表示回退到 [dateTimeOriginal]。
     */
    val displayDateTimeOriginal: String? = null,
    val createDate: String? = null,
    val modifyDate: String? = null,
    val offsetTimeOriginal: String? = null,
    val assetCreationEpochMs: Long? = null,
    val fileModifiedEpochMs: Long? = null,
    val latitudeWgs84: Double? = null,
    val longitudeWgs84: Double? = null,
    /**
     * iOS 专用：读取时 `PHAsset.location`（相册位置）的坐标。
     *
     * 与 [latitudeWgs84]/[longitudeWgs84]（文件 EXIF GPS）分开保存：iOS 原地改定位只写
     * PhotoKit 的 `PHAsset.location`，不会同步文件里的 GPS。撤销时若用文件快照，
     * 会把用户之前改过的相册位置又改回拍照时的坐标。
     */
    val assetLocationLatitude: Double? = null,
    val assetLocationLongitude: Double? = null,
    /** iOS 专用：是否成功读到 `PHAsset.location`，用于区分「相册里没有位置」与「读不到」。 */
    val assetLocationReadable: Boolean = false,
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
    /**
     * 读取时原图实际存在、但因二进制格式风险或只读约束无法写回的标签名
     *（如 `MakerNote`、`UserComment`、`GPSVersionID`、`GPSProcessingMethod`、`GPSAreaInformation`、`OffsetTime*`）。
     * 用于在隐私清理/修改后撤销时提示「部分原值无法恢复」，避免误以为已完全复原。
     */
    val nonRestorableTags: Set<String> = emptySet(),
)

/** 撤销时需要恢复的字段分组；由本次实际提交的补丁推导，避免撤销改写没动过的字段。 */
@Serializable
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
    /** UI 一律走多选 [PrivacyCleanOption]；以下谓词是各清理组合的唯一判断来源。 */
    fun hasPrivacyCleanup(): Boolean = privacyOptions.isNotEmpty()

    fun clearsAllMetadata(): Boolean = PrivacyCleanOption.ALL_METADATA in privacyOptions

    fun clearsLocationMetadata(): Boolean =
        PrivacyCleanOption.ALL_METADATA in privacyOptions || PrivacyCleanOption.LOCATION in privacyOptions

    fun clearsTimeMetadata(): Boolean =
        PrivacyCleanOption.ALL_METADATA in privacyOptions || PrivacyCleanOption.TIME in privacyOptions

    fun clearsDeviceMetadata(): Boolean =
        PrivacyCleanOption.ALL_METADATA in privacyOptions || PrivacyCleanOption.DEVICE in privacyOptions

    /**
     * 判断本次补丁是否仅涉及拍摄时间与定位修改。
     * iOS 端可借此走 PHAssetChangeRequest 零重编码快速路径，完整保留 Live Photo 与 iCloud 状态。
     */
    /** 是否在「清除定位」或「写入定位」；四个谓词共用，避免写法漂移。 */
    private fun touchesLocation(): Boolean =
        clearLocation || (newLatitudeWgs84 != null && newLongitudeWgs84 != null)

    fun isTimeOrLocationOnly(): Boolean {
        return !hasPrivacyCleanup() &&
            !renameToShootingTime &&
            newArtist == null &&
            !clearArtist &&
            newSoftware == null &&
            !clearSoftware &&
            rawTagOverrides.isEmpty() &&
            rawTagRemovals.isEmpty() &&
            (newDateTimeOriginal != null || touchesLocation())
    }

    /** 是否包含需要写回图片 EXIF/元数据本体的变更（不含纯文件重命名）。 */
    fun hasMetadataEdits(): Boolean {
        return newDateTimeOriginal != null ||
            touchesLocation() ||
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
        if (touchesLocation() || clearsLocationMetadata()) {
            add(RestoreScope.LOCATION)
        }
        if (newArtist != null || clearArtist || newSoftware != null || clearSoftware ||
            rawTagOverrides.isNotEmpty() || rawTagRemovals.isNotEmpty() || clearsDeviceMetadata()
        ) {
            add(RestoreScope.TAGS)
        }
    }

    /**
     * 本补丁实际可能写到的**具体原始标签**，用于把撤销时的「快照里全部可写标签」收窄到真正的改动面。
     *
     * 仅 [PrivacyCleanOption.ALL_METADATA] 返回 `null`（全量清理按快照全部可写标签恢复）；
     * 单项隐私清理（定位 / 时间 / 设备）精确展开对应 [ExifTagCatalog] 分组，避免只清理定位后撤销时
     * 把后续批次改过的作者、软件或时间字段一并覆盖回去。
     *
     * 显式写拍摄时间只落 `DateTimeOriginal`（`syncAllTimeFields` 时才连带 `DateTimeDigitized` /
     * `DateTime`），不能按整个 TIME 分组扩张：否则撤销克隆批次会把用户后来改过的另两个时间字段
     * 用旧值覆盖掉——这正是 restoreTags 收窄要消灭的缺陷，不能让它残留在 TIME 组内部。
     */
    fun touchedRawTags(): Set<String>? {
        if (clearsAllMetadata()) return null
        return buildSet {
            if (newDateTimeOriginal != null) {
                add("DateTimeOriginal")
                if (syncAllTimeFields) {
                    add("DateTimeDigitized")
                    add("DateTime")
                }
            }
            if (clearsTimeMetadata()) addAll(ExifTagCatalog.TIME_TAG_NAMES)
            when {
                clearLocation || clearsLocationMetadata() -> addAll(ExifTagCatalog.GPS_TAG_NAMES)
                newLatitudeWgs84 != null && newLongitudeWgs84 != null -> addAll(ExifTagCatalog.GPS_COORDINATE_TAG_NAMES)
            }
            if (clearsDeviceMetadata()) addAll(ExifTagCatalog.DEVICE_TAG_NAMES)
            // 分项隐私清理会同时删掉 XMP 里的同类副本（Android），撤销必须把整块 XMP 写回，
            // 否则「清理 → 撤销」会永久丢掉 XMP 侧的原值
            if (clearsLocationMetadata() || clearsTimeMetadata() || clearsDeviceMetadata()) add("XMP")
            if (newArtist != null || clearArtist) add("Artist")
            if (newSoftware != null || clearSoftware) add("Software")
            addAll(rawTagOverrides.keys)
            addAll(rawTagRemovals)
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
    /** 撤销虽成功写回可恢复字段，但存在未能还原的原值（如不可往返标签或读不到定位）。 */
    val partialRestore: Boolean = false,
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

    /**
     * 按需异步探测单张照片是否为动态/实况照片，供内置选择器在可见缩略图上展示角标。
     * 默认返回资产已有标记；Android 侧做轻量级 JPEG 头/尾探测并缓存，不阻塞相册分页。
     */
    suspend fun detectLiveOrMotionPhoto(asset: PhotoAssetRef): Boolean = asset.isLiveOrMotionPhoto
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
     *
     * [touchedRawTags] 是这些分组里**真正写过的标签名**（由 `MetadataPatch.touchedRawTags()` 推导）：
     * 非空时原始标签只回写这些键；为 null 表示无法精确列举（隐私清理）或旧调用，按快照全部可写标签恢复。
     */
    suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
        // 两者都没有默认值：省略即「全量恢复」是最危险的缺省，调用方必须显式决定
        // （隐私清理这类无法逐条列举的补丁才允许显式传 null）
        restoreScopes: Set<RestoreScope>?,
        touchedRawTags: Set<String>?,
    ): SaveResult

    /**
     * 将动态照片 / Live Photo 无损导出为一张新的静态照片（不修改原图）。
     */
    suspend fun exportStaticPhoto(asset: PhotoAssetRef): SaveResult
}
