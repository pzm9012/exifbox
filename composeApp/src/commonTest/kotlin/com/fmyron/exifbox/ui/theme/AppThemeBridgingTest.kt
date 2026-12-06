package com.fmyron.exifbox.ui.theme

import androidx.compose.material3.Typography as MaterialTypography
import androidx.compose.ui.graphics.toArgb
import com.fmyron.exifbox.ui.settings.AppColorSpec
import com.fmyron.exifbox.ui.settings.AppPaletteStyle
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.ThemeMode
import com.fmyron.exifbox.ui.settings.ThemeStyle
import com.materialkolor.hct.Hct
import io.github.suqi8.coui.kmp.theme.TextStyles as CouiTextStyles
import io.github.suqi8.coui.kmp.theme.darkColorScheme as couiDarkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme as couiLightColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 主题语义 token 的桥接回归。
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
    }

    /**
     * 9 档色彩风格 × 2 档规范：不仅验桥接透传，还要确保每档都产出**可用**的语义角色，
     * 以及色彩风格真的改变了色度（否则选定彩虹/单色等于没生效）。
     */
    @Test
    fun materialPaletteStylesProduceUsableRolesAcrossAllSpecs() {
        for (spec in AppColorSpec.entries) {
            for (style in AppPaletteStyle.entries) {
                val scheme = buildMaterialColorScheme(AppearanceConfig.BLUE_SEED_COLOR, isDark = false, style, spec)
                val bridged = scheme.toMiuixColors(isDark = false)
                assertEquals(scheme.primary, bridged.primary, "$style/$spec 桥接后 primary 必须一致")

                // 前景/背景角色不能自相撞，否则文字会糊在底色里
                assertNotEquals(scheme.primary, scheme.onPrimary, "$style/$spec primary/onPrimary 撞色")
                assertNotEquals(scheme.surfaceContainer, scheme.onSurface, "$style/$spec surface/onSurface 撞色")
                assertNotEquals(
                    scheme.surfaceContainerHighest,
                    scheme.surfaceContainerLowest,
                    "$style/$spec 容器层级没有拉开",
                )
            }

            // 单色风格必须显著低于 Expressive 的色度，否则说明 paletteStyle 没真正传下去
            val monochromeChroma = Hct.fromInt(
                buildMaterialColorScheme(AppearanceConfig.BLUE_SEED_COLOR, isDark = false, AppPaletteStyle.MONOCHROME, spec)
                    .primaryContainer.toArgb(),
            ).chroma
            val expressiveChroma = Hct.fromInt(
                buildMaterialColorScheme(AppearanceConfig.BLUE_SEED_COLOR, isDark = false, AppPaletteStyle.EXPRESSIVE, spec)
                    .primaryContainer.toArgb(),
            ).chroma
            assertTrue(
                monochromeChroma < expressiveChroma,
                "Monochrome chroma($monochromeChroma) 应低于 Expressive chroma($expressiveChroma)，当前规范 $spec",
            )
        }
    }

    /**
     * 首帧窗口底色必须与各引擎实际页面底色同源：Material 取生成的 `surfaceContainer`，
     * Miuix / COUI 保持固定值。这里锁住「新增引擎别漏首帧」这条结论（LEARNINGS G7）。
     */
    @Test
    fun launchBackgroundTracksEachEngineSurfaceColor() {
        val material = AppearanceConfig(style = ThemeStyle.MATERIAL)

        val expectedLight = buildMaterialColorScheme(
            AppearanceConfig.BLUE_SEED_COLOR,
            isDark = false,
            AppPaletteStyle.TONAL_SPOT,
            AppColorSpec.SPEC_2025,
        ).surfaceContainer.toArgb()
        val expectedDark = buildMaterialColorScheme(
            AppearanceConfig.BLUE_SEED_COLOR,
            isDark = true,
            AppPaletteStyle.TONAL_SPOT,
            AppColorSpec.SPEC_2025,
        ).surfaceContainer.toArgb()

        assertEquals(expectedLight, appearanceLaunchBackgroundArgb(material, systemDark = false))
        assertEquals(expectedDark, appearanceLaunchBackgroundArgb(material, systemDark = true))
        // 用户强制明暗优先于系统夜间模式
        assertEquals(expectedDark, appearanceLaunchBackgroundArgb(material.copy(mode = ThemeMode.DARK), systemDark = false))
        assertEquals(expectedLight, appearanceLaunchBackgroundArgb(material.copy(mode = ThemeMode.LIGHT), systemDark = true))

        assertEquals(0xFFFFFFFF.toInt(), appearanceLaunchBackgroundArgb(AppearanceConfig(style = ThemeStyle.MIUIX), systemDark = false))
        assertEquals(0xFF242424.toInt(), appearanceLaunchBackgroundArgb(AppearanceConfig(style = ThemeStyle.MIUIX), systemDark = true))
        assertEquals(0xFFF2F2F2.toInt(), appearanceLaunchBackgroundArgb(AppearanceConfig(style = ThemeStyle.COUI), systemDark = false))
        assertEquals(
            0xFF000000.toInt(),
            appearanceLaunchBackgroundArgb(AppearanceConfig(style = ThemeStyle.COUI, mode = ThemeMode.DARK), systemDark = false),
        )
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
                assertNotEquals(light.backgroundWithCard, light.labelPrimary, "$style/$spec COUI 底色/文字撞色")
            }
        }
    }

    @Test
    fun couiMonetMapsCardAndBarSurfaces() {
        val seed = AppearanceConfig.BLUE_SEED_COLOR
        val lightMd3 = buildMaterialColorScheme(seed, isDark = false)
        val light = buildCouiMonetColors(seed, isDark = false)
        // CouiCard 读 cardBackground、Surface 读 backgroundWithCard、导航栏读 bar：
        // 这些 token 必须来自 Monet 角色，否则会保留 COUI 硬编码的中性白/灰，与着色后的页面产生色差。
        assertEquals(lightMd3.surfaceBright, light.card)
        assertEquals(lightMd3.surfaceBright, light.cardBackground)
        assertEquals(lightMd3.surfaceContainer, light.backgroundWithCard)
        assertEquals(lightMd3.surfaceContainer, light.surfaceWithCard)
        assertEquals(lightMd3.surfaceContainerLowest, light.bar)
        assertEquals(lightMd3.surfaceContainerLowest, light.bottomBar)
        assertEquals(lightMd3.surfaceContainerHigh, light.surface)
        assertEquals(lightMd3.surface, light.background)

        val darkMd3 = buildMaterialColorScheme(seed, isDark = true)
        val dark = buildCouiMonetColors(seed, isDark = true)
        assertEquals(darkMd3.surfaceBright, dark.cardBackground)
        // 深色下 COUI 的卡片默认是 0x1AFFFFFF 半透明白，映射后应是实色 surfaceBright
        assertNotEquals(couiDarkColorScheme().cardBackground, dark.cardBackground)
    }
}
