package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.i18n.appStrings
import kotlin.math.roundToInt

/**
 * 相机参数（焦距 / 曝光补偿 / 闪光灯 / 白平衡）的展示格式化。
 * Android（ExifInterface）与 iOS（ImageIO 属性字典）读到的原始数值一致，格式化收敛在这里，
 * 避免两端各写一套导致「1 位小数」「±EV」等规则漂移。
 */
object CameraParamFormat {

    /** 焦距保留 1 位小数（mm）；非正数返回 null，由调用方决定是否回退原始字符串。 */
    fun focalLength(mm: Double): String? {
        if (mm <= 0.0) return null
        val rounded = (mm * 10.0).roundToInt() / 10.0
        return "${rounded}mm"
    }

    /** 闪光灯按 bit0 是否击发格式化；[flashBits] < 0 表示读不到，返回 null。 */
    fun flash(flashBits: Int): String? {
        if (flashBits < 0) return null
        return if ((flashBits and 0x1) != 0) {
            appStrings().flashFired
        } else {
            appStrings().flashDidNotFire
        }
    }

    /** 曝光补偿保留 1 位小数并带符号；零显示「0 EV」。 */
    fun exposureBias(ev: Double): String {
        val rounded = (ev * 10.0).roundToInt() / 10.0
        val numStr = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
        return when {
            rounded > 0.0 -> "+$numStr EV"
            rounded < 0.0 -> "$numStr EV"
            else -> "0 EV"
        }
    }

    /** 白平衡：0=自动 1=手动，其余读不到返回 null。 */
    fun whiteBalance(mode: Int): String? = when (mode) {
        0 -> appStrings().whiteBalanceAuto
        1 -> appStrings().whiteBalanceManual
        else -> null
    }
}
