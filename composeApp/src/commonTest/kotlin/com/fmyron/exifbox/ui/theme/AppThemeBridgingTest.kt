package com.fmyron.exifbox.ui.theme

import androidx.compose.material3.Typography as MaterialTypography
import com.fmyron.exifbox.ui.settings.AppColorSpec
import com.fmyron.exifbox.ui.settings.AppPaletteStyle
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import io.github.suqi8.coui.kmp.theme.TextStyles as CouiTextStyles
import io.github.suqi8.coui.kmp.theme.darkColorScheme as couiDarkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme as couiLightColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * COUI → Miuix 语义 token 的桥接回归。
 *
 * 页面里所有 `MiuixTheme.colorScheme.*` / `MiuixTheme.textStyles.*` 都来自这套映射；
 * 少映射或映射反了，Miuix 原语（Text/Icon）就会出现对比度问题，而这类问题单靠编译无法发现。
 */
class AppThemeBridgingTest {

    @Test
    fun lightSchemeKeepsSemanticColorTokens() {
        val coui = couiLightColorScheme()
        val miuix = coui.toMiuixColors()

        assertEquals(coui.primary, miuix.primary)
        assertEquals(coui.onPrimary, miuix.onPrimary)
        assertEquals(coui.backgroundWithCard, miuix.background)
        assertEquals(coui.backgroundWithCard, miuix.surface)
        assertEquals(coui.labelPrimary, miuix.onBackground)
        assertEquals(coui.labelPrimary, miuix.onSurface)
        assertEquals(coui.labelSecondary, miuix.onBackgroundVariant)
        assertEquals(coui.card, miuix.surfaceContainer)
        assertEquals(coui.divider, miuix.dividerLine)
        assertEquals(coui.mask, miuix.windowDimming)
        assertEquals(coui.sliderBackground, miuix.sliderBackground)
        assertEquals(coui.outline, miuix.outline)
        assertEquals(coui.error, miuix.error)
        assertEquals(coui.onError, miuix.onError)
    }

    @Test
    fun darkSchemeKeepsSemanticColorTokens() {
        val coui = couiDarkColorScheme()
        val miuix = coui.toMiuixColors()

        assertEquals(coui.primary, miuix.primary)
        assertEquals(coui.backgroundWithCard, miuix.background)
        assertEquals(coui.labelPrimary, miuix.onBackground)
        assertEquals(coui.card, miuix.surfaceContainer)
        assertEquals(coui.divider, miuix.dividerLine)
        assertEquals(coui.mask, miuix.windowDimming)
    }

    @Test
    fun textStylesMapToEquivalentSpTokens() {
        val coui = CouiTextStyles()
        val miuix = coui.toMiuixTextStyles()

        // 16sp 级
        assertEquals(coui.bodyXL, miuix.body1)
        assertEquals(coui.bodyXL, miuix.main)
        // 15sp / 14sp / 13sp / 12sp
        assertEquals(coui.bodyL, miuix.paragraph)
        assertEquals(coui.bodyM, miuix.body2)
        assertEquals(coui.bodyS, miuix.footnote1)
        assertEquals(coui.bodyXS, miuix.footnote2)
        // 标题与按钮
        assertEquals(coui.displayS, miuix.title1)
        assertEquals(coui.displayXS, miuix.title2)
        assertEquals(coui.headlineM, miuix.title3)
        assertEquals(coui.headlineS, miuix.title4)
        assertEquals(coui.headlineXS, miuix.headline1)
        assertEquals(coui.buttonL, miuix.button)
    }

    @Test
    fun materialLightAndDarkSchemesKeepSemanticColorTokens() {
        val light = buildMaterialColorScheme(AppearanceConfig.BLUE_SEED_COLOR, isDark = false, AppPaletteStyle.TONAL_SPOT, AppColorSpec.SPEC_2025)
        val bridgedLight = light.toMiuixColors(isDark = false)
        assertEquals(light.primary, bridgedLight.primary)
        assertEquals(light.onPrimary, bridgedLight.onPrimary)
        assertEquals(light.surfaceContainer, bridgedLight.background)
        assertEquals(light.surfaceContainer, bridgedLight.surface)
        assertEquals(light.surfaceBright, bridgedLight.surfaceContainer)
        assertEquals(light.onSurface, bridgedLight.onBackground)
        assertEquals(light.onSurfaceVariant, bridgedLight.onBackgroundVariant)
        assertEquals(light.outlineVariant, bridgedLight.dividerLine)
        assertEquals(light.error, bridgedLight.error)

        val dark = buildMaterialColorScheme(AppearanceConfig.BLUE_SEED_COLOR, isDark = true, AppPaletteStyle.EXPRESSIVE, AppColorSpec.SPEC_2025)
        val bridgedDark = dark.toMiuixColors(isDark = true)
        assertEquals(dark.primary, bridgedDark.primary)
        assertEquals(dark.surfaceContainer, bridgedDark.background)
        assertEquals(dark.surfaceBright, bridgedDark.surfaceContainer)
        assertEquals(dark.onSurface, bridgedDark.onBackground)
        assertEquals(dark.outlineVariant, bridgedDark.dividerLine)

        for (style in AppPaletteStyle.entries) {
            for (spec in AppColorSpec.entries) {
                val scheme = buildMaterialColorScheme(AppearanceConfig.BLUE_SEED_COLOR, isDark = false, style, spec)
                assertEquals(scheme.primary, scheme.toMiuixColors(isDark = false).primary)
            }
        }
    }

    @Test
    fun materialTypographyMapsToEquivalentSpTokens() {
        val m3 = MaterialTypography()
        val bridged = m3.toMiuixTextStyles()
        assertEquals(m3.bodyLarge, bridged.body1)
        assertEquals(m3.bodyLarge, bridged.main)
        assertEquals(m3.bodyMedium, bridged.body2)
        assertEquals(m3.bodySmall, bridged.footnote1)
        assertEquals(m3.labelSmall, bridged.footnote2)
        assertEquals(m3.titleMedium, bridged.headline1)
        assertEquals(m3.labelLarge, bridged.button)
        assertEquals(m3.headlineLarge, bridged.title1)
    }


    @Test
    fun couiMonetBuildsValidColorsAcrossAllPaletteStylesAndSpecs() {
        for (style in AppPaletteStyle.entries) {
            for (spec in AppColorSpec.entries) {
                val light = buildCouiMonetColors(AppearanceConfig.BLUE_SEED_COLOR, isDark = false, style, spec)
                val dark = buildCouiMonetColors(AppearanceConfig.BLUE_SEED_COLOR, isDark = true, style, spec)
                assertEquals(light.primary, light.toMiuixColors().primary)
                assertEquals(dark.primary, dark.toMiuixColors().primary)
            }
        }
    }
}
