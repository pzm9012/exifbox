package com.fmyron.exifbox.ui.settings

import io.github.suqi8.coui.kmp.theme.ColorSchemeMode as CouiColorSchemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppearanceDefaultsTest {

    @Test
    fun colorSchemeModeMapsMonetToggleAndLightDarkMode() {
        assertEquals(
            ColorSchemeMode.System,
            AppearanceConfig(style = ThemeStyle.MIUIX, mode = ThemeMode.SYSTEM, enableMonet = false).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.Light,
            AppearanceConfig(style = ThemeStyle.MIUIX, mode = ThemeMode.LIGHT, enableMonet = false).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.Dark,
            AppearanceConfig(style = ThemeStyle.MIUIX, mode = ThemeMode.DARK, enableMonet = false).toColorSchemeMode(),
        )
        assertEquals(
            ColorSchemeMode.MonetSystem,
            AppearanceConfig(style = ThemeStyle.MIUIX, mode = ThemeMode.SYSTEM, enableMonet = true).toColorSchemeMode(),
        )
        assertEquals(
            CouiColorSchemeMode.Dark,
            AppearanceConfig(style = ThemeStyle.COUI, mode = ThemeMode.DARK, enableMonet = false).toCouiColorSchemeMode(),
        )
        assertEquals(
            CouiColorSchemeMode.MonetSystem,
            AppearanceConfig(style = ThemeStyle.COUI, mode = ThemeMode.SYSTEM, enableMonet = true).toCouiColorSchemeMode(),
        )
    }

    @Test
    fun styleAndLegacyMigrationRoundTrip() {
        assertEquals(ThemeStyle.MIUIX, AppearanceDefaults.decodeStyle(null))
        assertEquals(ThemeStyle.MIUIX, AppearanceDefaults.decodeStyle("INVALID"))
        assertEquals(ThemeStyle.MATERIAL, AppearanceDefaults.decodeStyle(AppearanceDefaults.encodeStyle(ThemeStyle.MATERIAL)))
        assertEquals(ThemeStyle.COUI, AppearanceDefaults.decodeStyle(AppearanceDefaults.encodeStyle(ThemeStyle.COUI)))

        // Legacy persisted values migrate cleanly
        assertEquals(ThemeStyle.MIUIX, AppearanceDefaults.decodeStyle("MONET"))
        assertEquals(ThemeStyle.MIUIX, AppearanceDefaults.decodeStyle("MONET_BLUE"))
        assertEquals(ThemeStyle.COUI, AppearanceDefaults.decodeStyle("COUI_MONET"))
        assertEquals(ThemeStyle.MATERIAL, AppearanceDefaults.decodeStyle("MATERIAL_MONET"))
        assertTrue(AppearanceDefaults.legacyMonetEnabled("MONET"))
        assertTrue(AppearanceDefaults.legacyMonetEnabled("COUI_MONET"))
        assertFalse(AppearanceDefaults.legacyMonetEnabled("MIUIX"))
        assertFalse(AppearanceDefaults.legacyDynamicColor("MONET_BLUE"))
        assertTrue(AppearanceDefaults.legacyDynamicColor("MONET"))
    }

    @Test
    fun dynamicColorSeedAndPaletteSpecDefaults() {
        val defaultConfig = AppearanceConfig()
        assertFalse(defaultConfig.enableMonet)
        assertTrue(defaultConfig.dynamicColor)
        assertEquals(AppPaletteStyle.TONAL_SPOT, defaultConfig.paletteStyle)
        assertEquals(AppColorSpec.SPEC_2025, defaultConfig.colorSpec)
        assertNull(defaultConfig.seedKeyColor())
        assertEquals(AppearanceConfig.BLUE_SEED_COLOR, defaultConfig.copy(dynamicColor = false).seedKeyColor())

        // Spec 2025 auto-falls back to 2021 for unsupported palette styles
        assertEquals(AppColorSpec.SPEC_2025, AppColorSpec.SPEC_2025.effectiveFor(AppPaletteStyle.TONAL_SPOT))
        assertEquals(AppColorSpec.SPEC_2025, AppColorSpec.SPEC_2025.effectiveFor(AppPaletteStyle.EXPRESSIVE))
        assertEquals(AppColorSpec.SPEC_2021, AppColorSpec.SPEC_2025.effectiveFor(AppPaletteStyle.RAINBOW))
        assertEquals(AppColorSpec.SPEC_2021, AppColorSpec.SPEC_2025.effectiveFor(AppPaletteStyle.MONOCHROME))

        assertEquals(AppPaletteStyle.TONAL_SPOT, AppearanceDefaults.decodePaletteStyle(null))
        assertEquals(AppColorSpec.SPEC_2025, AppearanceDefaults.decodeColorSpec(null))
        AppPaletteStyle.entries.forEach { style ->
            assertEquals(style, AppearanceDefaults.decodePaletteStyle(AppearanceDefaults.encodePaletteStyle(style)))
        }
        AppColorSpec.entries.forEach { spec ->
            assertEquals(spec, AppearanceDefaults.decodeColorSpec(AppearanceDefaults.encodeColorSpec(spec)))
        }
    }
}
