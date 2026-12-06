package com.fmyron.exifbox.domain.usecase

import kotlin.math.abs
import kotlin.math.roundToInt

/** WGS-84 经纬度的统一展示格式（「31.2304° N, 121.4737° E」，6 位小数）。 */
object LatLonFormat {

    fun format(lat: Double, lon: Double): String {
        val latDir = if (lat >= 0.0) "N" else "S"
        val lonDir = if (lon >= 0.0) "E" else "W"
        return "${coord(abs(lat))}° $latDir, ${coord(abs(lon))}° $lonDir"
    }

    private fun coord(value: Double): String {
        val scaled = (value * 1_000_000.0).roundToInt() / 1_000_000.0
        return scaled.toString()
    }
}
