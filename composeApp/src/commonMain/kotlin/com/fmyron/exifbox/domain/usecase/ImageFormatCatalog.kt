package com.fmyron.exifbox.domain.usecase

/**
 * 跨平台图像格式红线：RAW / HEIC 清单、可原地写入格式与扩展名 → MIME 映射。
 * 集中在 commonMain 单一事实源，避免 Android / iOS 仓储与各导入入口重复维护；
 * 新增格式只需改这里。
 */
object ImageFormatCatalog {

    val RAW_EXTENSIONS: Set<String> = setOf(
        "dng", "arw", "cr2", "cr3", "nef", "raf", "orf", "rw2", "raw",
    )

    val RAW_MIME_TYPES: Set<String> = setOf(
        "image/x-adobe-dng",
        "image/dng",
        "image/x-sony-arw",
        "image/x-canon-cr2",
        "image/x-canon-cr3",
        "image/x-nikon-nef",
        "image/x-fuji-raf",
        "image/x-olympus-orf",
        "image/x-panasonic-rw2",
        "image/raw",
    )

    val HEIC_EXTENSIONS: Set<String> = setOf("heic", "heif")

    val HEIC_MIME_TYPES: Set<String> = setOf(
        "image/heic",
        "image/heif",
        "image/heic-sequence",
        "image/heif-sequence",
    )

    private val INPLACE_WRITABLE_MIMES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
    )

    /** 扩展名 → MIME；未收录返回 null，由调用方决定兜底值。 */
    fun mimeFromExtension(fileName: String): String? {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "heic", "heif" -> "image/heic"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "dng" -> "image/x-adobe-dng"
            "arw" -> "image/x-sony-arw"
            "cr2" -> "image/x-canon-cr2"
            "cr3" -> "image/x-canon-cr3"
            "nef" -> "image/x-nikon-nef"
            "raf" -> "image/x-fuji-raf"
            "orf" -> "image/x-olympus-orf"
            "rw2" -> "image/x-panasonic-rw2"
            "raw" -> "image/raw"
            else -> null
        }
    }

    fun isRawFormat(mimeType: String, fileName: String): Boolean {
        val mime = mimeType.lowercase()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return mime in RAW_MIME_TYPES || ext in RAW_EXTENSIONS
    }

    fun isHeicFormat(mimeType: String, fileName: String): Boolean {
        val mime = mimeType.lowercase()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return mime in HEIC_MIME_TYPES || ext in HEIC_EXTENSIONS
    }

    fun isJpegFormat(mimeType: String, fileName: String): Boolean {
        val mime = mimeType.lowercase()
        if (mime == "image/jpeg" || mime == "image/jpg") return true
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext == "jpg" || ext == "jpeg"
    }

    fun isInPlaceWritableFormat(mimeType: String, fileName: String): Boolean {
        if (isRawFormat(mimeType, fileName) || isHeicFormat(mimeType, fileName)) return false
        return mimeType.lowercase() in INPLACE_WRITABLE_MIMES
    }
}
