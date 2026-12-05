package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import kotlin.math.abs
import kotlin.math.roundToInt

/** 单条可克隆的 EXIF 项。 */
data class CloneExifItem(
    val id: String,
    val label: String,
    val displayValue: String,
    val tagKey: String? = null,
    val rawValue: String? = null,
    val isLocation: Boolean = false,
)

/**
 * 克隆 EXIF 的纯逻辑编排：从源照片提取可克隆 EXIF 列表，并根据勾选集合组装目标 MetadataPatch。
 */
object ExifClonePlanner {

    const val LOCATION_ITEM_ID: String = "__LOCATION__"

    private val GPS_RAW_KEYS = setOf(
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
        "GPSProcessingMethod",
        "GPSAreaInformation",
    )

    private val EXCLUDED_CLONE_KEYS = setOf(
        "Xmp",
        "Orientation",
        "ColorSpace",
        "ImageWidth",
        "ImageLength",
    )

    private val TAG_LABELS = mapOf(
        "DateTimeOriginal" to "拍摄时间",
        "DateTimeDigitized" to "数字化时间",
        "DateTime" to "修改时间",
        "Make" to "相机品牌",
        "Model" to "相机型号",
        "LensMake" to "镜头品牌",
        "LensModel" to "镜头型号",
        "BodySerialNumber" to "机身序列号",
        "LensSerialNumber" to "镜头序列号",
        "CameraOwnerName" to "相机所有者",
        "FocalLength" to "焦距",
        "FocalLengthIn35mmFilm" to "等效 35mm 焦距",
        "ExposureTime" to "曝光时间",
        "FNumber" to "光圈",
        "PhotographicSensitivity" to "ISO 感光度",
        "Flash" to "闪光灯",
        "WhiteBalance" to "白平衡",
        "ExposureBiasValue" to "曝光补偿 (EV)",
        "MeteringMode" to "测光模式",
        "ImageDescription" to "图片描述",
        "Software" to "处理软件",
        "Artist" to "作者",
        "Copyright" to "版权",
        "UserComment" to "用户备注",
    )

    fun extractCloneableItems(source: PhotoMetadataBundle): List<CloneExifItem> {
        val items = mutableListOf<CloneExifItem>()
        val s = source.structured

        // 1. 位置信息合并为单条可读勾选框
        if (s.latitudeWgs84 != null && s.longitudeWgs84 != null) {
            val latDir = if (s.latitudeWgs84 >= 0.0) "N" else "S"
            val lonDir = if (s.longitudeWgs84 >= 0.0) "E" else "W"
            val latStr = ((abs(s.latitudeWgs84) * 1_000_000.0).roundToInt() / 1_000_000.0).toString()
            val lonStr = ((abs(s.longitudeWgs84) * 1_000_000.0).roundToInt() / 1_000_000.0).toString()
            items += CloneExifItem(
                id = LOCATION_ITEM_ID,
                label = "位置信息 (GPS)",
                displayValue = "$latStr° $latDir, $lonStr° $lonDir",
                isLocation = true,
            )
        }

        // 2. 其余可写 EXIF / TIFF 标签（排除 File/Asset、XMP、受保护字段及已合并的 GPS 原始字段）
        val seenKeys = mutableSetOf<String>()
        source.rawTags.forEach { tag ->
            if (!tag.isWritable) return@forEach
            if (tag.group == "File/Asset" || tag.group == "XMP") return@forEach
            if (tag.key in EXCLUDED_CLONE_KEYS || tag.key in GPS_RAW_KEYS) return@forEach
            if (!seenKeys.add(tag.key)) return@forEach
            if (tag.rawValue.isBlank()) return@forEach

            val friendly = TAG_LABELS[tag.key]
            val label = if (friendly != null) "$friendly (${tag.key})" else tag.key
            items += CloneExifItem(
                id = tag.key,
                label = label,
                displayValue = tag.displayValue,
                tagKey = tag.key,
                rawValue = tag.rawValue,
            )
        }
        return items
    }

    fun buildPatch(
        source: PhotoMetadataBundle,
        items: List<CloneExifItem>,
        selectedIds: Set<String>,
    ): MetadataPatch {
        val selected = items.filter { it.id in selectedIds }
        if (selected.isEmpty()) return MetadataPatch()

        var newDateTimeOriginal: String? = null
        var newArtist: String? = null
        var newSoftware: String? = null
        var newLat: Double? = null
        var newLon: Double? = null
        val rawOverrides = linkedMapOf<String, String>()

        selected.forEach { item ->
            if (item.isLocation) {
                newLat = source.structured.latitudeWgs84
                newLon = source.structured.longitudeWgs84
                return@forEach
            }
            val key = item.tagKey ?: return@forEach
            val value = item.rawValue ?: return@forEach
            when (key) {
                "DateTimeOriginal" -> newDateTimeOriginal = value
                "Artist" -> newArtist = value
                "Software" -> newSoftware = value
                else -> rawOverrides[key] = value
            }
        }

        return MetadataPatch(
            newDateTimeOriginal = newDateTimeOriginal,
            // 克隆模式严格按用户勾选的各项写入，不擅自覆盖未勾选的数字化/修改时间
            syncAllTimeFields = false,
            newLatitudeWgs84 = newLat,
            newLongitudeWgs84 = newLon,
            newArtist = newArtist,
            newSoftware = newSoftware,
            rawTagOverrides = rawOverrides,
        )
    }

    /** 判断两张照片是否指向同一资产（兼容 MediaStore URI、SAF URI 与文件路径对比）。 */
    fun isSamePhoto(a: PhotoAssetRef, b: PhotoAssetRef): Boolean {
        if (a.id == b.id) return true
        if (a.uriOrPath == b.uriOrPath) return true
        val pathA = a.displayPath?.trim()?.takeIf { it.isNotEmpty() }
        val pathB = b.displayPath?.trim()?.takeIf { it.isNotEmpty() }
        return pathA != null && pathB != null && pathA == pathB
    }
}
