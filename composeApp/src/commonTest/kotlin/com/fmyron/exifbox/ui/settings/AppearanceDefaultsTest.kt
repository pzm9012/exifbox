package com.fmyron.exifbox.ui.settings

import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppearanceDefaultsTest {

    @Test
    fun mapsAllStyleAndModeCombinationsToColorSchemeMode() {
        assertEquals(
            ColorSchemeMode.System,
            AppearanceConfig(ThemeStyle.MIUIX, ThemeMode.SYSTEM).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.Light,
            AppearanceConfig(ThemeStyle.MIUIX, ThemeMode.LIGHT).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.Dark,
            AppearanceConfig(ThemeStyle.MIUIX, ThemeMode.DARK).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.MonetSystem,
            AppearanceConfig(ThemeStyle.MONET, ThemeMode.SYSTEM).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.MonetLight,
            AppearanceConfig(ThemeStyle.MONET, ThemeMode.LIGHT).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.MonetDark,
            AppearanceConfig(ThemeStyle.MONET, ThemeMode.DARK).toColorSchemeMode(),
        )
    }

    @Test
    fun decodesUnknownValuesToDefaults() {
        assertEquals(ThemeStyle.MIUIX, AppearanceDefaults.decodeStyle(null))
        assertEquals(ThemeStyle.MIUIX, AppearanceDefaults.decodeStyle("INVALID"))
        assertEquals(ThemeStyle.MONET, AppearanceDefaults.decodeStyle(AppearanceDefaults.encodeStyle(ThemeStyle.MONET)))

        assertEquals(ThemeMode.SYSTEM, AppearanceDefaults.decodeMode(null))
        assertEquals(ThemeMode.SYSTEM, AppearanceDefaults.decodeMode("INVALID"))
        assertEquals(ThemeMode.DARK, AppearanceDefaults.decodeMode(AppearanceDefaults.encodeMode(ThemeMode.DARK)))
    }

    @Test
    fun decodesAndMapsCouiThemeStyles() {
        assertEquals(ThemeStyle.COUI, AppearanceDefaults.decodeStyle("COUI"))
        assertEquals(ThemeStyle.COUI_MONET, AppearanceDefaults.decodeStyle("COUI_MONET"))
        assertEquals("COUI", AppearanceDefaults.encodeStyle(ThemeStyle.COUI))
        assertEquals("COUI_MONET", AppearanceDefaults.encodeStyle(ThemeStyle.COUI_MONET))
        assertEquals(
            io.github.suqi8.coui.kmp.theme.ColorSchemeMode.Dark,
            AppearanceConfig(style = ThemeStyle.COUI, mode = ThemeMode.DARK).toCouiColorSchemeMode(),
        )
        assertEquals(
            io.github.suqi8.coui.kmp.theme.ColorSchemeMode.MonetSystem,
            AppearanceConfig(style = ThemeStyle.COUI_MONET, mode = ThemeMode.SYSTEM).toCouiColorSchemeMode(),
        )
    }

    @Test
    fun distinguishesDynamicMonetFromFixedMonetBlue() {
        assertEquals(ThemeStyle.MONET_BLUE, AppearanceDefaults.decodeStyle("MONET_BLUE"))
        assertEquals("MONET_BLUE", AppearanceDefaults.encodeStyle(ThemeStyle.MONET_BLUE))
        assertEquals(
            ColorSchemeMode.MonetSystem,
            AppearanceConfig(style = ThemeStyle.MONET_BLUE, mode = ThemeMode.SYSTEM).toColorSchemeMode(),
        )
        assertNull(AppearanceConfig(style = ThemeStyle.MONET).miuixKeyColor())
        assertNull(AppearanceConfig(style = ThemeStyle.MIUIX).miuixKeyColor())
        assertEquals(
            AppearanceConfig.MIUIX_MONET_BLUE_KEY_COLOR,
            AppearanceConfig(style = ThemeStyle.MONET_BLUE).miuixKeyColor(),
        )
    }
}
