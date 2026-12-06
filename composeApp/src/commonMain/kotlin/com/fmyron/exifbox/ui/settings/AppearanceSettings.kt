package com.fmyron.exifbox.ui.settings

import androidx.compose.ui.graphics.Color
import com.materialkolor.dynamiccolor.ColorSpec
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode as CouiColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeColorSpec as CouiThemeColorSpec
import io.github.suqi8.coui.kmp.theme.ThemePaletteStyle as CouiThemePaletteStyle
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec as MiuixThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle as MiuixThemePaletteStyle

/** 界面风格：Miuix / Material / COUI。 */
enum class ThemeStyle {
    MIUIX,
    MATERIAL,
    COUI,
    ;

    val isCoui: Boolean
        get() = this == COUI

    val isMaterial: Boolean
        get() = this == MATERIAL
}

/** 浅深主题模式。 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** Monet 色彩风格（三套引擎共用同一套 9 档风格）。 */
enum class AppPaletteStyle(val displayName: String) {
    TONAL_SPOT("TonalSpot"),
    NEUTRAL("Neutral"),
    VIBRANT("Vibrant"),
    EXPRESSIVE("Expressive"),
    RAINBOW("Rainbow"),
    FRUIT_SALAD("FruitSalad"),
    MONOCHROME("Monochrome"),
    FIDELITY("Fidelity"),
    CONTENT("Content"),
    ;

    val supportsSpec2025: Boolean
        get() = this == TONAL_SPOT ||
            this == NEUTRAL ||
            this == VIBRANT ||
            this == EXPRESSIVE
}

/** Monet 色彩规范版本。 */
enum class AppColorSpec(val displayName: String) {
    SPEC_2021("Material 3 (2021)"),
    SPEC_2025("Expressive (2025)"),
    ;

    fun effectiveFor(style: AppPaletteStyle): AppColorSpec =
        if (this == SPEC_2025 && !style.supportsSpec2025) SPEC_2021 else this
}

/** 设置页「主题」分组下的外观与交互配置。 */
data class AppearanceConfig(
    val style: ThemeStyle = ThemeStyle.MIUIX,
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val enableMonet: Boolean = false,
    val dynamicColor: Boolean = true,
    val paletteStyle: AppPaletteStyle = AppPaletteStyle.TONAL_SPOT,
    val colorSpec: AppColorSpec = AppColorSpec.SPEC_2025,
    val enableBlur: Boolean = true,
    val enablePredictiveBack: Boolean = true,
) {
    /** 当前是否生效 Monet 调色链路：Material 恒为真，Miuix/COUI 取决于 [enableMonet]。 */
    val usesMonetPalette: Boolean
        get() = style.isMaterial || enableMonet

    fun toColorSchemeMode(): ColorSchemeMode = if (enableMonet) {
        when (mode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
            ThemeMode.LIGHT -> ColorSchemeMode.MonetLight
            ThemeMode.DARK -> ColorSchemeMode.MonetDark
        }
    } else {
        when (mode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.System
            ThemeMode.LIGHT -> ColorSchemeMode.Light
            ThemeMode.DARK -> ColorSchemeMode.Dark
        }
    }

    fun toCouiColorSchemeMode(): CouiColorSchemeMode = if (enableMonet) {
        when (mode) {
            ThemeMode.SYSTEM -> CouiColorSchemeMode.MonetSystem
            ThemeMode.LIGHT -> CouiColorSchemeMode.MonetLight
            ThemeMode.DARK -> CouiColorSchemeMode.MonetDark
        }
    } else {
        when (mode) {
            ThemeMode.SYSTEM -> CouiColorSchemeMode.System
            ThemeMode.LIGHT -> CouiColorSchemeMode.Light
            ThemeMode.DARK -> CouiColorSchemeMode.Dark
        }
    }

    /** 动态颜色关闭时返回固定蓝色 #3482FF，开启时返回 null 以启用系统动态取色。 */
    fun seedKeyColor(): Color? = if (dynamicColor) null else BLUE_SEED_COLOR

    fun effectiveMiuixColorSpec(): MiuixThemeColorSpec = when (colorSpec.effectiveFor(paletteStyle)) {
        AppColorSpec.SPEC_2021 -> MiuixThemeColorSpec.Spec2021
        AppColorSpec.SPEC_2025 -> MiuixThemeColorSpec.Spec2025
    }

    fun toMiuixPaletteStyle(): MiuixThemePaletteStyle = when (paletteStyle) {
        AppPaletteStyle.TONAL_SPOT -> MiuixThemePaletteStyle.TonalSpot
        AppPaletteStyle.NEUTRAL -> MiuixThemePaletteStyle.Neutral
        AppPaletteStyle.VIBRANT -> MiuixThemePaletteStyle.Vibrant
        AppPaletteStyle.EXPRESSIVE -> MiuixThemePaletteStyle.Expressive
        AppPaletteStyle.RAINBOW -> MiuixThemePaletteStyle.Rainbow
        AppPaletteStyle.FRUIT_SALAD -> MiuixThemePaletteStyle.FruitSalad
        AppPaletteStyle.MONOCHROME -> MiuixThemePaletteStyle.Monochrome
        AppPaletteStyle.FIDELITY -> MiuixThemePaletteStyle.Fidelity
        AppPaletteStyle.CONTENT -> MiuixThemePaletteStyle.Content
    }

    fun effectiveCouiColorSpec(): CouiThemeColorSpec = when (colorSpec.effectiveFor(paletteStyle)) {
        AppColorSpec.SPEC_2021 -> CouiThemeColorSpec.Spec2021
        AppColorSpec.SPEC_2025 -> CouiThemeColorSpec.Spec2025
    }

    fun toCouiPaletteStyle(): CouiThemePaletteStyle = when (paletteStyle) {
        AppPaletteStyle.TONAL_SPOT -> CouiThemePaletteStyle.TonalSpot
        AppPaletteStyle.NEUTRAL -> CouiThemePaletteStyle.Neutral
        AppPaletteStyle.VIBRANT -> CouiThemePaletteStyle.Vibrant
        AppPaletteStyle.EXPRESSIVE -> CouiThemePaletteStyle.Expressive
        AppPaletteStyle.RAINBOW -> CouiThemePaletteStyle.Rainbow
        AppPaletteStyle.FRUIT_SALAD -> CouiThemePaletteStyle.FruitSalad
        AppPaletteStyle.MONOCHROME -> CouiThemePaletteStyle.Monochrome
        AppPaletteStyle.FIDELITY -> CouiThemePaletteStyle.Fidelity
        AppPaletteStyle.CONTENT -> CouiThemePaletteStyle.Content
    }

    fun effectiveMaterialColorSpec(): ColorSpec.SpecVersion = when (colorSpec.effectiveFor(paletteStyle)) {
        AppColorSpec.SPEC_2021 -> ColorSpec.SpecVersion.SPEC_2021
        AppColorSpec.SPEC_2025 -> ColorSpec.SpecVersion.SPEC_2025
    }

    companion object {
        val BLUE_SEED_COLOR = Color(0xFF3482FF)
    }
}

/** 宿主层接入的外观配置与持久化回调。 */
class AppearanceOptions(
    val config: AppearanceConfig,
    val onConfigChange: (AppearanceConfig) -> Unit,
)

/** 外观配置的编解码纯函数（commonMain 可直接单测），兼容旧版风格枚举值迁移。 */
object AppearanceDefaults {
    fun encodeStyle(style: ThemeStyle): String = style.name

    fun decodeStyle(stored: String?): ThemeStyle = when (stored) {
        "MIUIX", "MONET", "MONET_BLUE" -> ThemeStyle.MIUIX
        "MATERIAL", "MATERIAL_MONET" -> ThemeStyle.MATERIAL
        "COUI", "COUI_MONET" -> ThemeStyle.COUI
        else -> ThemeStyle.MIUIX
    }

    fun legacyMonetEnabled(storedStyle: String?): Boolean =
        storedStyle == "MONET" || storedStyle == "MONET_BLUE" || storedStyle == "COUI_MONET" || storedStyle == "MATERIAL_MONET"

    fun legacyDynamicColor(storedStyle: String?): Boolean = storedStyle != "MONET_BLUE"

    fun encodeMode(mode: ThemeMode): String = mode.name

    fun decodeMode(stored: String?): ThemeMode {
        return ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.SYSTEM
    }

    fun encodePaletteStyle(style: AppPaletteStyle): String = style.name

    fun decodePaletteStyle(stored: String?): AppPaletteStyle {
        return AppPaletteStyle.entries.firstOrNull { it.name == stored } ?: AppPaletteStyle.TONAL_SPOT
    }

    fun encodeColorSpec(spec: AppColorSpec): String = spec.name

    fun decodeColorSpec(stored: String?): AppColorSpec {
        return AppColorSpec.entries.firstOrNull { it.name == stored } ?: AppColorSpec.SPEC_2025
    }
}
