package com.fmyron.exifbox.ui.theme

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
}
