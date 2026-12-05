package com.fmyron.exifbox.domain.usecase

data class ExifDateTimeParts(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
)

/**
 * 纯 Kotlin EXIF 日期时间与时区工具（兼容 Android / iOS commonMain）。
 */
object ExifDateTimeUtils {

    private val EXIF_DATE_TIME_REGEX =
        Regex("""^(\d{4}):(\d{2}):(\d{2}) (\d{2}):(\d{2}):(\d{2})$""")

    private val FLEXIBLE_DATE_TIME_REGEX =
        Regex("""^(\d{4})[-:/.](\d{1,2})[-:/.](\d{1,2})[\sT]+(\d{1,2}):(\d{1,2})(?::(\d{1,2}))?$""")

    private val OFFSET_REGEX = Regex("""^([+-])(\d{2}):(\d{2})$""")

    val COMMON_OFFSETS: List<String> = listOf(
        "-12:00",
        "-11:00",
        "-10:00",
        "-09:00",
        "-08:00",
        "-07:00",
        "-06:00",
        "-05:00",
        "-04:00",
        "-03:30",
        "-03:00",
        "-02:00",
        "-01:00",
        "+00:00",
        "+01:00",
        "+02:00",
        "+03:00",
        "+03:30",
        "+04:00",
        "+04:30",
        "+05:00",
        "+05:30",
        "+05:45",
        "+06:00",
        "+06:30",
        "+07:00",
        "+08:00",
        "+09:00",
        "+09:30",
        "+10:00",
        "+11:00",
        "+12:00",
        "+13:00",
        "+14:00",
    )

    fun parse(exifString: String?): ExifDateTimeParts? {
        val raw = exifString?.trim() ?: return null
        val match = EXIF_DATE_TIME_REGEX.matchEntire(raw) ?: return null
        val (yStr, mStr, dStr, hStr, minStr, sStr) = match.destructured
        val year = yStr.toIntOrNull() ?: return null
        val month = mStr.toIntOrNull() ?: return null
        val day = dStr.toIntOrNull() ?: return null
        val hour = hStr.toIntOrNull() ?: return null
        val minute = minStr.toIntOrNull() ?: return null
        val second = sStr.toIntOrNull() ?: return null

        if (year !in 1900..2100) return null
        if (month !in 1..12) return null
        if (day !in 1..daysInMonth(year, month)) return null
        if (hour !in 0..23) return null
        if (minute !in 0..59) return null
        if (second !in 0..59) return null

        return ExifDateTimeParts(
            year = year,
            month = month,
            day = day,
            hour = hour,
            minute = minute,
            second = second,
        )
    }

    /** 解析用户手动输入的日期时间，兼容 `-`、`:`、`/`、`.` 分隔与省略秒数。 */
    fun parseFlexible(input: String?): ExifDateTimeParts? {
        val raw = input?.trim() ?: return null
        val match = FLEXIBLE_DATE_TIME_REGEX.matchEntire(raw) ?: return null
        val yStr = match.groupValues[1]
        val mStr = match.groupValues[2]
        val dStr = match.groupValues[3]
        val hStr = match.groupValues[4]
        val minStr = match.groupValues[5]
        val sStr = match.groupValues[6]

        val year = yStr.toIntOrNull() ?: return null
        val month = mStr.toIntOrNull() ?: return null
        val day = dStr.toIntOrNull() ?: return null
        val hour = hStr.toIntOrNull() ?: return null
        val minute = minStr.toIntOrNull() ?: return null
        val second = if (sStr.isEmpty()) 0 else (sStr.toIntOrNull() ?: return null)

        if (year !in 1900..2100) return null
        if (month !in 1..12) return null
        if (day !in 1..daysInMonth(year, month)) return null
        if (hour !in 0..23) return null
        if (minute !in 0..59) return null
        if (second !in 0..59) return null

        return ExifDateTimeParts(
            year = year,
            month = month,
            day = day,
            hour = hour,
            minute = minute,
            second = second,
        )
    }

    fun format(parts: ExifDateTimeParts): String {
        val clampedDay = parts.day.coerceIn(1, daysInMonth(parts.year, parts.month))
        return "${pad4(parts.year)}:${pad2(parts.month)}:${pad2(clampedDay)} " +
            "${pad2(parts.hour)}:${pad2(parts.minute)}:${pad2(parts.second)}"
    }

    /** 按照片拍摄时间生成 IMG_YYYYMMDD_HHMMSS.<ext> 文件名；无法解析拍摄时间时返回 null。 */
    fun buildShootingTimeFileName(
        exifDateTime: String?,
        originalFileName: String,
    ): String? {
        val parts = parse(exifDateTime) ?: return null
        val clampedDay = parts.day.coerceIn(1, daysInMonth(parts.year, parts.month))
        val ext = originalFileName
            .substringAfterLast('.', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() && it.length <= 8 && it.all { ch -> ch.isLetterOrDigit() } }
            ?: "jpg"
        return "IMG_${pad4(parts.year)}${pad2(parts.month)}${pad2(clampedDay)}_" +
            "${pad2(parts.hour)}${pad2(parts.minute)}${pad2(parts.second)}.$ext"
    }

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 30
    }

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun parseOffsetMinutes(offset: String?): Int? {
        val raw = offset?.trim() ?: return null
        val match = OFFSET_REGEX.matchEntire(raw) ?: return null
        val sign = if (match.groupValues[1] == "-") -1 else 1
        val hours = match.groupValues[2].toIntOrNull() ?: return null
        val minutes = match.groupValues[3].toIntOrNull() ?: return null
        if (hours > 14 || minutes > 59) return null
        return sign * (hours * 60 + minutes)
    }

    fun formatEpochMillisToDisplay(epochMs: Long, offsetMinutes: Int = 0): String {
        val parts = epochMillisToParts(epochMs, offsetMinutes)
        return "${pad4(parts.year)}-${pad2(parts.month)}-${pad2(parts.day)} " +
            "${pad2(parts.hour)}:${pad2(parts.minute)}:${pad2(parts.second)}"
    }

    fun formatEpochMillisToExif(epochMs: Long, offsetMinutes: Int = 0): String {
        return format(epochMillisToParts(epochMs, offsetMinutes))
    }

    /**
     * 在当前 EXIF 墙钟时间上加减秒数，用于批量「相对偏移」与「按序递增」。
     * EXIF 时间是本地墙钟时间，秒数偏移与具体时区无关，因此按无时区算术处理。
     */
    fun addSeconds(exifDateTime: String?, deltaSeconds: Long): String? {
        val parts = parse(exifDateTime) ?: return null
        val totalSeconds = daysFromCivil(parts.year, parts.month, parts.day) * 86400L +
            parts.hour * 3600L + parts.minute * 60L + parts.second + deltaSeconds
        return format(partsFromEpochSeconds(totalSeconds))
    }

    private fun epochMillisToParts(epochMs: Long, offsetMinutes: Int): ExifDateTimeParts {
        val totalSeconds = floorDiv(epochMs, 1000L) + offsetMinutes * 60L
        return partsFromEpochSeconds(totalSeconds)
    }

    private fun partsFromEpochSeconds(totalSeconds: Long): ExifDateTimeParts {
        val days = floorDiv(totalSeconds, 86400L)
        val secOfDay = floorMod(totalSeconds, 86400L).toInt()
        val hour = secOfDay / 3600
        val minute = (secOfDay % 3600) / 60
        val second = secOfDay % 60

        // Howard Hinnant civil_from_days
        val z = days + 719468L
        val era = (if (z >= 0) z else z - 146096L) / 146097L
        val doe = z - era * 146097L
        val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = doy - (153L * mp + 2L) / 5L + 1L
        val m = mp + (if (mp < 10L) 3L else -9L)
        val year = (y + (if (m <= 2L) 1L else 0L)).toInt()

        return ExifDateTimeParts(
            year = year,
            month = m.toInt(),
            day = d.toInt(),
            hour = hour,
            minute = minute,
            second = second,
        )
    }

    /** Howard Hinnant days_from_civil，返回 1970-01-01 起的天数。 */
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = if (month > 2) month - 3 else month + 9
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    private fun floorDiv(a: Long, b: Long): Long {
        var r = a / b
        if ((a xor b) < 0L && r * b != a) r--
        return r
    }

    private fun floorMod(a: Long, b: Long): Long {
        return a - floorDiv(a, b) * b
    }

    private fun pad2(value: Int): String = value.toString().padStart(2, '0')
    private fun pad4(value: Int): String = value.toString().padStart(4, '0')
}
