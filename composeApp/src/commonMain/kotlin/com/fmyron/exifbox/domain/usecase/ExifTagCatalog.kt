package com.fmyron.exifbox.domain.usecase

/**
 * 跨平台 EXIF 标签目录：GPS / 时间 / 设备 / 保护 / 只读清单的规范裸名唯一来源。
 *
 * Android `ExifInterface` 的 `TAG_*` 常量值与这里的裸名完全一致（如 `TAG_GPS_LATITUDE == "GPSLatitude"`），
 * Android 仓储可直接引用本目录；iOS ImageIO 需按命名空间派生路径（`exif:` / `tiff:` / `exifEX:` / `xmp:`）。
 * 新增或调整标签只改这里，两端隐私清理与克隆排除清单全部跟随，避免两端平行清单漂移
 * （曾因此出现 iOS 位置清理比 Android 少清 12 项 GPS 标签、TIME 清理缺 SubSec 的行为差异）。
 */
object ExifTagCatalog {

    /** 隐私全清理后必须救回的方向与色彩/宽高类标签（铁律 2）。 */
    val PROTECTED_TAG_NAMES: Set<String> = setOf(
        "Orientation",
        "ColorSpace",
        "ImageWidth",
        "ImageLength",
    )

    /** 业务约定只读标签（不提供时区编辑；TIME 隐私清理仍可按 [TIME_TAG_NAMES] 一并清除）。 */
    val READ_ONLY_TAG_NAMES: Set<String> = setOf(
        "OffsetTimeOriginal",
        "OffsetTimeDigitized",
        "OffsetTime",
    )

    /** 仅设置经纬度坐标时实际写入的 4 个核心 GPS 标签。 */
    val GPS_COORDINATE_TAG_NAMES: Set<String> = setOf(
        "GPSLatitude",
        "GPSLatitudeRef",
        "GPSLongitude",
        "GPSLongitudeRef",
    )

    /** 位置类 GPS 标签全集；两端「位置」隐私清理都以它为准。 */
    val GPS_TAG_NAMES: Set<String> = setOf(
        "GPSVersionID",
        "GPSLatitude",
        "GPSLatitudeRef",
        "GPSLongitude",
        "GPSLongitudeRef",
        "GPSAltitude",
        "GPSAltitudeRef",
        "GPSTimeStamp",
        "GPSDateStamp",
        "GPSSatellites",
        "GPSStatus",
        "GPSMeasureMode",
        "GPSDOP",
        "GPSSpeedRef",
        "GPSSpeed",
        "GPSTrackRef",
        "GPSTrack",
        "GPSImgDirectionRef",
        "GPSImgDirection",
        "GPSMapDatum",
        "GPSDestLatitudeRef",
        "GPSDestLatitude",
        "GPSDestLongitudeRef",
        "GPSDestLongitude",
        "GPSDestBearingRef",
        "GPSDestBearing",
        "GPSDestDistanceRef",
        "GPSDestDistance",
        "GPSDifferential",
        "GPSHPositioningError",
        "GPSProcessingMethod",
        "GPSAreaInformation",
    )

    /** 时间类标签全集（含数字化/修改时间、时区偏移与子秒）。 */
    val TIME_TAG_NAMES: Set<String> = setOf(
        "DateTimeOriginal",
        "DateTimeDigitized",
        "DateTime",
        "OffsetTimeOriginal",
        "OffsetTimeDigitized",
        "OffsetTime",
        "SubSecTimeOriginal",
        "SubSecTimeDigitized",
        "SubSecTime",
    )

    /** 设备与软件类标签全集。 */
    val DEVICE_TAG_NAMES: Set<String> = setOf(
        "Make",
        "Model",
        "LensMake",
        "LensModel",
        "BodySerialNumber",
        "LensSerialNumber",
        "CameraOwnerName",
        "Software",
        "Artist",
        "Copyright",
        "UserComment",
        // 机身生成的唯一影像 ID：隐私清理按设备信息清除，克隆时必须排除（否则等于把源图身份复制给别的照片）
        "ImageUniqueID",
    )
}
