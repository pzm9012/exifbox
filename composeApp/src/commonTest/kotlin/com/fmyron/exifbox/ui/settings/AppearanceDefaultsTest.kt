package com.fmyron.exifbox.ui.settings

import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
