package com.fmyron.exifbox.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.ThemeStyle
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.Colors as CouiColors
import io.github.suqi8.coui.kmp.theme.TextStyles as CouiTextStyles
import io.github.suqi8.coui.kmp.theme.ThemeController as CouiThemeController
import top.yukonga.miuix.kmp.theme.Colors as MiuixColors
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles as MiuixTextStyles
import top.yukonga.miuix.kmp.theme.ThemeController as MiuixThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

/** 当前激活的界面风格，供主题自适应组件在 Miuix 与 COUI 之间切换。 */
val LocalThemeStyle = staticCompositionLocalOf { ThemeStyle.MIUIX }

/**
 * 应用统一主题入口：
 * - Miuix / Miuix Monet：直接使用 [MiuixTheme]；
 * - COUI / COUI Monet：启用真实 [COUITheme]（ColorOS 17 色彩、排版、交互反馈与动态取色），
 *   并将 [COUITheme.colorScheme] 与 [COUITheme.textStyles] 精确映射到 [MiuixTheme]，确保所有子组件配色与字号一致。
 */
@Composable
fun ExifBoxTheme(
    appearance: AppearanceConfig,
    content: @Composable () -> Unit,
) {
    if (appearance.style.isCoui) {
        val couiMode = appearance.toCouiColorSchemeMode()
        val couiController = remember(couiMode) {
            CouiThemeController(colorSchemeMode = couiMode)
        }
        COUITheme(controller = couiController) {
            val couiIndication = LocalIndication.current
            val couiOverscrollFactory = LocalOverscrollFactory.current
            val bridgedColors = COUITheme.colorScheme.toMiuixColors()
            val bridgedTextStyles = COUITheme.textStyles.toMiuixTextStyles()
            MiuixTheme(
                colors = bridgedColors,
                textStyles = bridgedTextStyles,
            ) {
                CompositionLocalProvider(
                    LocalThemeStyle provides appearance.style,
                    LocalIndication provides couiIndication,
                    LocalOverscrollFactory provides couiOverscrollFactory,
                    MiuixLocalContentColor provides bridgedColors.onBackground,
                ) {
                    content()
                }
            }
        }
    } else {
        val colorSchemeMode = appearance.toColorSchemeMode()
        val keyColor = appearance.miuixKeyColor()
        val miuixController = remember(colorSchemeMode, keyColor) {
            MiuixThemeController(
                colorSchemeMode = colorSchemeMode,
                keyColor = keyColor,
            )
        }
        MiuixTheme(controller = miuixController) {
            CompositionLocalProvider(LocalThemeStyle provides appearance.style) {
                content()
            }
        }
    }
}

internal fun CouiColors.toMiuixColors(): MiuixColors {
    return if (isDark) {
        miuixDarkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primaryText,
            onPrimaryVariant = onPrimary,
            error = error,
            onError = onError,
            errorContainer = errorTextBg,
            onErrorContainer = onError,
            disabledPrimary = disable,
            disabledOnPrimary = disabledOnPrimaryButton,
            disabledPrimaryButton = disable,
            disabledOnPrimaryButton = disabledOnPrimaryButton,
            primaryContainer = containerTheme,
            onPrimaryContainer = labelOnColor,
            secondary = secondary,
            onSecondary = primaryText,
            secondaryVariant = secondaryVariant,
            disabledSecondaryVariant = disabledSecondaryVariant,
            secondaryContainer = secondaryButton,
            onSecondaryContainer = labelPrimary,
            tertiaryContainer = container8,
            onTertiaryContainer = labelPrimary,
            background = backgroundWithCard,
            onBackground = labelPrimary,
            onBackgroundVariant = labelSecondary,
            surface = backgroundWithCard,
            onSurface = labelPrimary,
            surfaceVariant = surface,
            onSurfaceSecondary = labelPrimaryVariant,
            onSurfaceVariantSummary = labelSecondary,
            onSurfaceVariantActions = labelSecondary,
            disabledOnSurface = disabledNeutral,
            surfaceContainer = card,
            onSurfaceContainer = labelPrimary,
            onSurfaceContainerVariant = labelSecondary,
            surfaceContainerHigh = surface,
            onSurfaceContainerHigh = labelPrimary,
            surfaceContainerHighest = surfaceContainerHighest,
            onSurfaceContainerHighest = labelPrimary,
            outline = outline,
            dividerLine = divider,
            windowDimming = mask,
            sliderBackground = sliderBackground,
        )
    } else {
        miuixLightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primaryText,
            onPrimaryVariant = onPrimary,
            error = error,
            onError = onError,
            errorContainer = errorTextBg,
            onErrorContainer = onError,
            disabledPrimary = disable,
            disabledOnPrimary = disabledOnPrimaryButton,
            disabledPrimaryButton = disable,
            disabledOnPrimaryButton = disabledOnPrimaryButton,
            primaryContainer = containerTheme,
            onPrimaryContainer = labelOnColor,
            secondary = secondary,
            onSecondary = primaryText,
            secondaryVariant = secondaryVariant,
            disabledSecondaryVariant = disabledSecondaryVariant,
            secondaryContainer = secondaryButton,
            onSecondaryContainer = labelPrimary,
            tertiaryContainer = container8,
            onTertiaryContainer = labelPrimary,
            background = backgroundWithCard,
            onBackground = labelPrimary,
            onBackgroundVariant = labelSecondary,
            surface = backgroundWithCard,
            onSurface = labelPrimary,
            surfaceVariant = surface,
            onSurfaceSecondary = labelPrimaryVariant,
            onSurfaceVariantSummary = labelSecondary,
            onSurfaceVariantActions = labelSecondary,
            disabledOnSurface = disabledNeutral,
            surfaceContainer = card,
            onSurfaceContainer = labelPrimary,
            onSurfaceContainerVariant = labelSecondary,
            surfaceContainerHigh = surface,
            onSurfaceContainerHigh = labelPrimary,
            surfaceContainerHighest = surfaceContainerHighest,
            onSurfaceContainerHighest = labelPrimary,
            outline = outline,
            dividerLine = divider,
            windowDimming = mask,
            sliderBackground = sliderBackground,
        )
    }
}

/**
 * 将 COUI 默认字号体系按实际 sp 规格 1:1 对齐至 Miuix 语义 token：
 * - displayS(32) / displayXS(24) / headlineM(20) / headlineS(18) -> title1..title4
 * - headlineXS(16 Medium) -> headline1 / headline2
 * - bodyXL(16) / bodyL(15) / bodyM(14) / bodyS(13) / bodyXS(12) -> body1 / paragraph / body2 / footnote1 / footnote2
 * - buttonL(16 Medium) -> button
 */
internal fun CouiTextStyles.toMiuixTextStyles(): MiuixTextStyles = MiuixTextStyles(
    main = bodyXL,
    paragraph = bodyL,
    body1 = bodyXL,
    body2 = bodyM,
    button = buttonL,
    footnote1 = bodyS,
    footnote2 = bodyXS,
    headline1 = headlineXS,
    headline2 = headlineXS,
    subtitle = bodyM,
    title1 = displayS,
    title2 = displayXS,
    title3 = headlineM,
    title4 = headlineS,
)
