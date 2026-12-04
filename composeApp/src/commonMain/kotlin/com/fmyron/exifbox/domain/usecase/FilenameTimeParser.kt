package com.fmyron.exifbox.domain.usecase

/**
 * 从常见手机/相机/微信/截屏文件名中提取拍摄时间，输出标准 EXIF 格式 "yyyy:MM:dd HH:mm:ss"。
 */
object FilenameTimeParser {

    private val STANDARD_REGEX = Regex("""(\d{4})[-_]?(\d{2})[-_]?(\d{2})[-_ T](\d{2})[-_:]?(\d{2})[-_:]?(\d{2})""")
    private val WECHAT_MILLIS_REGEX = Regex("""(?:mmexport|wx_camera_)(\d{13})""")

    fun extractExifDateTime(fileName: String): String? {
        STANDARD_REGEX.find(fileName)?.let { match ->
            val (y, m, d, h, min, s) = match.destructured
            val year = y.toIntOrNull() ?: return@let
            val month = m.toIntOrNull() ?: return@let
            val day = d.toIntOrNull() ?: return@let
            val hour = h.toIntOrNull() ?: return@let
            val minute = min.toIntOrNull() ?: return@let
            val second = s.toIntOrNull() ?: return@let
            if (month in 1..12 &&
                day in 1..ExifDateTimeUtils.daysInMonth(year, month) &&
                hour in 0..23 &&
                minute in 0..59 &&
                second in 0..59
            ) {
                return "$y:$m:$d $h:$min:$s"
            }
        }
        return null
    }

    fun extractWechatEpochMillis(fileName: String): Long? {
        return WECHAT_MILLIS_REGEX.find(fileName)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    fun extractExifDateTimeOrWechat(fileName: String, offsetMinutes: Int = 8 * 60): String? {
        extractExifDateTime(fileName)?.let { return it }
        val wechatMillis = extractWechatEpochMillis(fileName) ?: return null
        return ExifDateTimeUtils.formatEpochMillisToExif(wechatMillis, offsetMinutes)
    }
}
