package com.fmyron.exifbox.domain

/**
 * 全部 [SaveResult.errorCode] 的唯一事实源。
 * 平台仓库与 controller 都从这里取常量，禁止再散落字符串字面量；
 * 新增错误码先登记在这里（与界面上已有的 `errorMessage` 本地化文案配套）。
 */
object SaveErrorCodes {
    /** RAW 全平台只读（铁律 3）。 */
    const val RAW_READ_ONLY = "RAW_READ_ONLY"

    /** 当前格式不支持原地写入。 */
    const val UNSUPPORTED_INPLACE_FORMAT = "UNSUPPORTED_INPLACE_FORMAT"

    /** 当前格式不支持「存为新图」写回。 */
    const val UNSUPPORTED_FORMAT = "UNSUPPORTED_FORMAT"

    /** Android ExifInterface 写不了 HEIC（铁律 3）。 */
    const val ANDROID_HEIC_WRITE_UNSUPPORTED = "ANDROID_HEIC_WRITE_UNSUPPORTED"

    /** 只读 URI（如系统照片选择器的 picker URI），仅支持存为新图。 */
    const val READ_ONLY_URI = "READ_ONLY_URI"

    /** Motion Photo 禁止原地全量清理（铁律 3）。 */
    const val MOTION_PHOTO_PROTECTED = "MOTION_PHOTO_PROTECTED"

    /** 当前照片不是动态照片 / Live Photo 或未检测到内嵌视频。 */
    const val NOT_MOTION_PHOTO = "NOT_MOTION_PHOTO"

    /** 当前动态照片格式暂不支持无损导出为静态照片（如 Android HEIC 或无法校验 MP4 载荷）。 */
    const val MOTION_PHOTO_EXPORT_UNSUPPORTED = "MOTION_PHOTO_EXPORT_UNSUPPORTED"

    /** 写权限被拒绝。 */
    const val PERMISSION_DENIED = "PERMISSION_DENIED"

    /** Android 写回路径的未预期错误。 */
    const val ANDROID_WRITE_ERROR = "ANDROID_WRITE_ERROR"

    /** iOS 写回路径的未预期错误。 */
    const val IOS_WRITE_ERROR = "IOS_WRITE_ERROR"

    /** iOS 只允许原地改时间/定位，其余字段需另存（铁律 5）。 */
    const val IOS_EXIF_INPLACE_UNSUPPORTED = "IOS_EXIF_INPLACE_UNSUPPORTED"

    /** 分享导入等来源拿不到 `assetIdentifier`，无法定位 PHAsset。 */
    const val READ_ONLY_SHARE_SOURCE = "READ_ONLY_SHARE_SOURCE"

    /** iOS PhotoKit performChanges 提交失败。 */
    const val PHOTOKIT_CHANGE_FAILED = "PHOTOKIT_CHANGE_FAILED"

    /** iOS 撤销时按 localIdentifier 找不到 PHAsset。 */
    const val ASSET_MISSING = "ASSET_MISSING"

    /** 克隆前读目标快照失败：跳过写入，避免改原图后无法撤销。 */
    const val SNAPSHOT_READ_FAILED = "SNAPSHOT_READ_FAILED"

    /** controller 逐张写入时捕获到的未预期异常。 */
    const val UNEXPECTED_WRITE_ERROR = "UNEXPECTED_WRITE_ERROR"

    /** controller 逐张撤销时捕获到的未预期异常。 */
    const val UNEXPECTED_RESTORE_ERROR = "UNEXPECTED_RESTORE_ERROR"
}
