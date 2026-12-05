package com.fmyron.exifbox.ui.settings

import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode as CouiColorSchemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode

/** 界面风格：Miuix / Miuix Monet（系统动态取色）/ Miuix Monet 蓝色 / COUI / COUI Monet。 */
enum class ThemeStyle {
    MIUIX,
    MONET,
    MONET_BLUE,
    COUI,
    COUI_MONET,
    ;

    val isCoui: Boolean
        get() = this == COUI || this == COUI_MONET
}

/** 主题明暗模式。 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** 设置页「主题」分组下的外观与交互配置。 */
data class AppearanceConfig(
    val style: ThemeStyle = ThemeStyle.MIUIX,
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val enableBlur: Boolean = true,
    val enablePredictiveBack: Boolean = true,
) {
    fun toColorSchemeMode(): ColorSchemeMode = when (style) {
        ThemeStyle.MIUIX, ThemeStyle.COUI -> when (mode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.System
            ThemeMode.LIGHT -> ColorSchemeMode.Light
            ThemeMode.DARK -> ColorSchemeMode.Dark
        }
        ThemeStyle.MONET, ThemeStyle.MONET_BLUE, ThemeStyle.COUI_MONET -> when (mode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
            ThemeMode.LIGHT -> ColorSchemeMode.MonetLight
            ThemeMode.DARK -> ColorSchemeMode.MonetDark
        }
    }

    /** Miuix Monet 蓝色使用固定主色 #3482FF；其余模式返回 null 以启用系统动态取色或默认配色。 */
    fun miuixKeyColor(): Color? = when (style) {
        ThemeStyle.MONET_BLUE -> MIUIX_MONET_BLUE_KEY_COLOR
        else -> null
    }

    fun toCouiColorSchemeMode(): CouiColorSchemeMode = when (style) {
        ThemeStyle.COUI, ThemeStyle.MIUIX -> when (mode) {
            ThemeMode.SYSTEM -> CouiColorSchemeMode.System
            ThemeMode.LIGHT -> CouiColorSchemeMode.Light
            ThemeMode.DARK -> CouiColorSchemeMode.Dark
        }
        ThemeStyle.COUI_MONET, ThemeStyle.MONET, ThemeStyle.MONET_BLUE -> when (mode) {
            ThemeMode.SYSTEM -> CouiColorSchemeMode.MonetSystem
            ThemeMode.LIGHT -> CouiColorSchemeMode.MonetLight
            ThemeMode.DARK -> CouiColorSchemeMode.MonetDark
        }
    }

    companion object {
        val MIUIX_MONET_BLUE_KEY_COLOR = Color(0xFF3482FF)
    }
}

/** 宿主层接入的外观配置与持久化回调。 */
class AppearanceOptions(
    val config: AppearanceConfig,
    val onConfigChange: (AppearanceConfig) -> Unit,
)

/** 外观配置的编解码纯函数（commonMain 可直接单测）。 */
object AppearanceDefaults {
    fun encodeStyle(style: ThemeStyle): String = style.name

    fun decodeStyle(stored: String?): ThemeStyle {
        return ThemeStyle.entries.firstOrNull { it.name == stored } ?: ThemeStyle.MIUIX
    }

    fun encodeMode(mode: ThemeMode): String = mode.name

    fun decodeMode(stored: String?): ThemeMode {
        return ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.SYSTEM
    }
}
