package com.fmyron.exifbox.domain.usecase

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * WGS-84 与 GCJ-02 坐标系双向转换。
 * EXIF 标准始终存储 WGS-84；国内底图展示与选点前/后通过此工具做偏移校正。
 */
object CoordTransform {
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323

    fun wgs84ToGcj02(lat: Double, lon: Double): Pair<Double, Double> {
        if (isOutsideChina(lat, lon)) return lat to lon
        val (dLat, dLon) = delta(lat, lon)
        return (lat + dLat) to (lon + dLon)
    }

    fun gcj02ToWgs84(lat: Double, lon: Double): Pair<Double, Double> {
        if (isOutsideChina(lat, lon)) return lat to lon
        val (dLat, dLon) = delta(lat, lon)
        return (lat - dLat) to (lon - dLon)
    }

    /**
     * 是否在中国大陆/海南/台湾范围之外（域外坐标一律透传，铁律 4）。
     *
     * 第一层仍是传统包围盒——它的已知问题是把韩国、日本西部、蒙古、印度大部、新加坡等邻国
     * 一并框进来；第二层用 [CHINA_OUTLINE] 粗粒度轮廓做偶奇判定 + 海南/台湾矩形补齐，
     * 把这些国家明确排除。精度目标是国界级（首尔/新加坡/德里/乌兰巴托不再误判），
     * 边境县城级的误判可接受：GCJ-02 只用于展示层校正与回写前逆变换，误判的代价是
     * 几百米的展示偏差，不会破坏 WGS-84 落盘。
     */
    private fun isOutsideChina(lat: Double, lon: Double): Boolean {
        if (lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271) return true
        if (inHainan(lat, lon) || inTaiwan(lat, lon)) return false
        return !inChinaPolygon(lat, lon)
    }

    /** 海南岛矩形（多边形只画到雷州半岛，海南单独补齐）。 */
    private fun inHainan(lat: Double, lon: Double): Boolean =
        lat in 17.9..20.25 && lon in 108.4..111.2

    /** 台湾岛矩形（台湾适用国内地图的 GCJ-02 校正）。 */
    private fun inTaiwan(lat: Double, lon: Double): Boolean =
        lat in 21.7..25.55 && lon in 119.8..122.2

    /**
     * 中国疆域粗粒度轮廓（lon, lat 交替，约 60 点，沿国界/海岸线取点）。
     * 只用于 GCJ-02 适用性判断，不是边界数据，不得用于任何展示或导航用途。
     */
    private val CHINA_OUTLINE = doubleArrayOf(
        // 西部国界：帕米尔 → 阿克赛钦 → 喜马拉雅 → 藏南 → 滇缅
        73.60, 39.45, 74.90, 36.95, 79.00, 35.40, 78.40, 32.60, 81.00, 30.20,
        84.20, 28.90, 88.60, 27.90, 92.10, 27.80, 97.50, 28.30, 98.00, 25.90,
        97.60, 23.90, 99.10, 22.10, 101.20, 21.20, 102.10, 22.40, 105.50, 22.90,
        107.50, 21.60, 108.10, 21.55,
        // 南部海岸：北部湾 → 雷州 → 珠江口 → 闽 → 浙 → 长江口 → 江苏
        109.60, 21.40, 110.40, 20.30, 112.00, 21.60, 113.80, 22.25, 116.50, 23.30,
        118.10, 24.45, 119.60, 25.90, 121.20, 27.80, 122.00, 29.80, 121.90, 32.10,
        120.90, 33.40, 119.50, 34.80, 120.30, 36.10, 122.20, 36.80, 122.60, 37.40,
        // 渤海/黄海海岸：山东半岛 → 渤海湾 → 辽东半岛 → 鸭绿江
        120.50, 37.50, 119.20, 37.10, 117.70, 38.60, 121.60, 38.95, 123.50, 39.80,
        124.40, 40.00, 125.50, 41.20, 128.10, 41.40, 129.50, 42.40, 130.70, 42.45,
        // 东北国界：图们 → 乌苏里 → 黑龙江 → 漠河 → 额尔古纳 → 蒙古边界
        131.30, 44.80, 133.20, 45.60, 134.80, 47.70, 132.00, 49.90, 126.50, 52.70,
        122.40, 53.50, 119.00, 52.00, 116.70, 49.80, 111.00, 45.50, 105.00, 41.90,
        // 西北国界：甘肃北山 → 阿尔泰 → 伊犁 → 帕米尔（闭合）
        98.60, 42.60, 96.40, 42.80, 90.90, 46.90, 85.50, 47.20, 83.00, 47.00,
        80.40, 44.90, 80.30, 42.90, 76.00, 40.40,
    )

    /** 标准 even-odd 射线法（向 -∞ 经度方向引射线，统计边界交点个数的奇偶）。 */
    private fun inChinaPolygon(lat: Double, lon: Double): Boolean {
        var inside = false
        var j = CHINA_OUTLINE.size - 2
        var i = 0
        while (i < CHINA_OUTLINE.size) {
            val lonI = CHINA_OUTLINE[i]
            val latI = CHINA_OUTLINE[i + 1]
            val lonJ = CHINA_OUTLINE[j]
            val latJ = CHINA_OUTLINE[j + 1]
            if ((latI > lat) != (latJ > lat) &&
                lon < (lonJ - lonI) * (lat - latI) / (latJ - latI) + lonI
            ) {
                inside = !inside
            }
            j = i
            i += 2
        }
        return inside
    }

    private fun delta(lat: Double, lon: Double): Pair<Double, Double> {
        var dLat = transformLat(lon - 105.0, lat - 35.0)
        var dLon = transformLon(lon - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLon = (dLon * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return dLat to dLon
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLon(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }
}
