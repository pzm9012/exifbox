package com.fmyron.exifbox.ui.settings

import top.yukonga.miuix.kmp.theme.ColorSchemeMode

/** 界面风格：标准 Miuix 蓝或基于系统壁纸的 Monet 动态取色。 */
enum class ThemeStyle {
    MIUIX,
    MONET,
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
        ThemeStyle.MIUIX -> when (mode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.System
            ThemeMode.LIGHT -> ColorSchemeMode.Light
            ThemeMode.DARK -> ColorSchemeMode.Dark
        }
        ThemeStyle.MONET -> when (mode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
            ThemeMode.LIGHT -> ColorSchemeMode.MonetLight
            ThemeMode.DARK -> ColorSchemeMode.MonetDark
        }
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
