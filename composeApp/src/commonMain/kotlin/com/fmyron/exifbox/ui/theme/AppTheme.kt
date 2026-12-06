package com.fmyron.exifbox.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme as MaterialColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography as MaterialTypography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.fmyron.exifbox.platform.rememberPlatformDynamicSeedColor
import com.fmyron.exifbox.ui.settings.AppColorSpec
import com.fmyron.exifbox.ui.settings.AppPaletteStyle
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.ThemeMode
import com.fmyron.exifbox.ui.settings.ThemeStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.Colors as CouiColors
import io.github.suqi8.coui.kmp.theme.TextStyles as CouiTextStyles
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode as CouiColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController as CouiThemeController
import io.github.suqi8.coui.kmp.theme.darkColorScheme as couiDarkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme as couiLightColorScheme
import top.yukonga.miuix.kmp.theme.Colors as MiuixColors
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles as MiuixTextStyles
import top.yukonga.miuix.kmp.theme.ThemeController as MiuixThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

/** 当前激活的界面风格，供主题自适应组件在 Miuix、Material 3 Expressive 与 COUI 之间切换。 */
val LocalThemeStyle = staticCompositionLocalOf { ThemeStyle.MIUIX }

/**
 * 应用统一主题入口：
 * - Miuix：直接使用 [MiuixTheme]，按配置透传 Monet / 动态取色 / 色彩风格 / 色彩规范；
 * - COUI：启用真实 [COUITheme]，按配置透传 Monet / 动态取色 / 色彩风格 / 色彩规范并桥接至 [MiuixTheme]；
 * - Material：启用 [MaterialExpressiveTheme] + [MotionScheme.expressive] + material-color-utilities 9 档风格/规范，并桥接至 [MiuixTheme]。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExifBoxTheme(
    appearance: AppearanceConfig,
    content: @Composable () -> Unit,
) {
    when {
        appearance.style.isMaterial -> {
            val isDark = resolveIsDark(appearance.mode)
            val dynamicSeed = if (appearance.dynamicColor) {
                rememberPlatformDynamicSeedColor(isDark)
            } else {
                null
            }
            val seedColor = dynamicSeed ?: AppearanceConfig.BLUE_SEED_COLOR
            val colorScheme = remember(seedColor, isDark, appearance.paletteStyle, appearance.colorSpec) {
                buildMaterialColorScheme(
                    seedColor = seedColor,
                    isDark = isDark,
                    paletteStyle = appearance.paletteStyle,
                    colorSpec = appearance.colorSpec,
                )
            }
            // 与 Miuix / COUI 的 ThemeController 对齐：切换色彩风格 / 规范 / 明暗时颜色平滑过渡，而不是硬跳。
            val animatedColorScheme = colorScheme.animateAsState()
            MaterialExpressiveTheme(
                colorScheme = animatedColorScheme,
                motionScheme = MotionScheme.expressive(),
            ) {
                val materialIndication = LocalIndication.current
                val materialOverscrollFactory = LocalOverscrollFactory.current
                val bridgedColors = MaterialTheme.colorScheme.toMiuixColors(isDark = isDark)
                val bridgedTextStyles = MaterialTheme.typography.toMiuixTextStyles()
                MiuixTheme(
                    colors = bridgedColors,
                    textStyles = bridgedTextStyles,
                ) {
                    CompositionLocalProvider(
                        LocalThemeStyle provides appearance.style,
                        LocalIndication provides materialIndication,
                        LocalOverscrollFactory provides materialOverscrollFactory,
                        MiuixLocalContentColor provides bridgedColors.onBackground,
                    ) {
                        content()
                    }
                }
            }
        }

        appearance.style.isCoui -> {
            val isDark = resolveIsDark(appearance.mode)
            val baseCouiMode = when (appearance.mode) {
                ThemeMode.SYSTEM -> CouiColorSchemeMode.System
                ThemeMode.LIGHT -> CouiColorSchemeMode.Light
                ThemeMode.DARK -> CouiColorSchemeMode.Dark
            }
            val dynamicSeed = if (appearance.enableMonet && appearance.dynamicColor) {
                rememberPlatformDynamicSeedColor(isDark)
            } else {
                null
            }
            // coui-ui 2.1.0 内置的 colorsFromSeed 基于 material-color-utilities 5.0 编译，
            // 与 Miuix 0.9.5-rc04 引入的 6.1.0 存在 DynamicScheme$Platform ABI 冲突；
            // 因此 COUI 的 Monet 模式直接基于 6.1.0 生成并注入 lightColors/darkColors，完全绕开该冲突。
            val couiController = remember(
                baseCouiMode,
                appearance.enableMonet,
                appearance.dynamicColor,
                dynamicSeed,
                appearance.paletteStyle,
                appearance.colorSpec,
            ) {
                if (appearance.enableMonet) {
                    val seed = dynamicSeed ?: AppearanceConfig.BLUE_SEED_COLOR
                    CouiThemeController(
                        colorSchemeMode = baseCouiMode,
                        lightColors = buildCouiMonetColors(seed, isDark = false, appearance.paletteStyle, appearance.colorSpec),
                        darkColors = buildCouiMonetColors(seed, isDark = true, appearance.paletteStyle, appearance.colorSpec),
                    )
                } else {
                    CouiThemeController(colorSchemeMode = baseCouiMode)
                }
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
        }

        else -> {
            val isDark = resolveIsDark(appearance.mode)
            val colorSchemeMode = appearance.toColorSchemeMode()
            val dynamicSeed = if (appearance.enableMonet && appearance.dynamicColor) {
                rememberPlatformDynamicSeedColor(isDark)
            } else {
                null
            }
            val keyColor = if (!appearance.enableMonet) {
                null
            } else {
                // seedKeyColor()：动态颜色关闭时给固定蓝色，开启时返回 null（此时用系统动态色，读不到再兜底蓝色）。
                dynamicSeed ?: appearance.seedKeyColor() ?: AppearanceConfig.BLUE_SEED_COLOR
            }
            val colorSpec = appearance.effectiveMiuixColorSpec()
            val paletteStyle = appearance.toMiuixPaletteStyle()
            val miuixController = remember(colorSchemeMode, keyColor, colorSpec, paletteStyle) {
                MiuixThemeController(
                    colorSchemeMode = colorSchemeMode,
                    keyColor = keyColor,
                    colorSpec = colorSpec,
                    paletteStyle = paletteStyle,
                )
            }
            MiuixTheme(controller = miuixController) {
                CompositionLocalProvider(LocalThemeStyle provides appearance.style) {
                    content()
                }
            }
        }
    }
}

internal fun buildMaterialColorScheme(
    seedColor: Color,
    isDark: Boolean,
    paletteStyle: AppPaletteStyle = AppPaletteStyle.TONAL_SPOT,
    colorSpec: AppColorSpec = AppColorSpec.SPEC_2025,
): MaterialColorScheme {
    val hct = Hct.fromInt(seedColor.toArgb())
    val specVersion = when (colorSpec.effectiveFor(paletteStyle)) {
        AppColorSpec.SPEC_2021 -> ColorSpec.SpecVersion.SPEC_2021
        AppColorSpec.SPEC_2025 -> ColorSpec.SpecVersion.SPEC_2025
    }
    val scheme = when (paletteStyle) {
        AppPaletteStyle.TONAL_SPOT -> SchemeTonalSpot(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.NEUTRAL -> SchemeNeutral(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.VIBRANT -> SchemeVibrant(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.EXPRESSIVE -> SchemeExpressive(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.RAINBOW -> SchemeRainbow(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.FRUIT_SALAD -> SchemeFruitSalad(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.MONOCHROME -> SchemeMonochrome(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.FIDELITY -> SchemeFidelity(hct, isDark, 0.0, specVersion)
        AppPaletteStyle.CONTENT -> SchemeContent(hct, isDark, 0.0, specVersion)
    }
    return MaterialColorScheme(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceDim = Color(scheme.surfaceDim),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
        primaryFixed = Color(scheme.primaryFixed),
        primaryFixedDim = Color(scheme.primaryFixedDim),
        onPrimaryFixed = Color(scheme.onPrimaryFixed),
        onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
        secondaryFixed = Color(scheme.secondaryFixed),
        secondaryFixedDim = Color(scheme.secondaryFixedDim),
        onSecondaryFixed = Color(scheme.onSecondaryFixed),
        onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
        tertiaryFixed = Color(scheme.tertiaryFixed),
        tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
        onTertiaryFixed = Color(scheme.onTertiaryFixed),
        onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant),
    )
}

/**
 * Material [MaterialColorScheme] 的逐色过渡：切换色彩风格 / 色彩规范 / 明暗时颜色平滑过渡，
 * 与 Miuix / COUI 的 ThemeController 行为对齐，避免「硬跳」。
 */
@Composable
internal fun MaterialColorScheme.animateAsState(): MaterialColorScheme {
    @Composable
    fun animate(color: Color): Color = animateColorAsState(
        targetValue = color,
        animationSpec = spring(),
        label = "material_color_transition",
    ).value

    return MaterialColorScheme(
        primary = animate(primary),
        onPrimary = animate(onPrimary),
        primaryContainer = animate(primaryContainer),
        onPrimaryContainer = animate(onPrimaryContainer),
        inversePrimary = animate(inversePrimary),
        secondary = animate(secondary),
        onSecondary = animate(onSecondary),
        secondaryContainer = animate(secondaryContainer),
        onSecondaryContainer = animate(onSecondaryContainer),
        tertiary = animate(tertiary),
        onTertiary = animate(onTertiary),
        tertiaryContainer = animate(tertiaryContainer),
        onTertiaryContainer = animate(onTertiaryContainer),
        background = animate(background),
        onBackground = animate(onBackground),
        surface = animate(surface),
        onSurface = animate(onSurface),
        surfaceVariant = animate(surfaceVariant),
        onSurfaceVariant = animate(onSurfaceVariant),
        surfaceTint = animate(surfaceTint),
        inverseSurface = animate(inverseSurface),
        inverseOnSurface = animate(inverseOnSurface),
        error = animate(error),
        onError = animate(onError),
        errorContainer = animate(errorContainer),
        onErrorContainer = animate(onErrorContainer),
        outline = animate(outline),
        outlineVariant = animate(outlineVariant),
        scrim = animate(scrim),
        surfaceBright = animate(surfaceBright),
        surfaceDim = animate(surfaceDim),
        surfaceContainer = animate(surfaceContainer),
        surfaceContainerHigh = animate(surfaceContainerHigh),
        surfaceContainerHighest = animate(surfaceContainerHighest),
        surfaceContainerLow = animate(surfaceContainerLow),
        surfaceContainerLowest = animate(surfaceContainerLowest),
        primaryFixed = animate(primaryFixed),
        primaryFixedDim = animate(primaryFixedDim),
        onPrimaryFixed = animate(onPrimaryFixed),
        onPrimaryFixedVariant = animate(onPrimaryFixedVariant),
        secondaryFixed = animate(secondaryFixed),
        secondaryFixedDim = animate(secondaryFixedDim),
        onSecondaryFixed = animate(onSecondaryFixed),
        onSecondaryFixedVariant = animate(onSecondaryFixedVariant),
        tertiaryFixed = animate(tertiaryFixed),
        tertiaryFixedDim = animate(tertiaryFixedDim),
        onTertiaryFixed = animate(onTertiaryFixed),
        onTertiaryFixedVariant = animate(onTertiaryFixedVariant),
    )
}

/**
 * 明暗解析：三套引擎共用，避免同一段 `when` 在主题入口里重复三遍。
 * 首帧底色那条路径拿到的是宿主传入的 `systemDark`，所以它在 [appearanceLaunchBackgroundArgb] 里单独处理。
 */
@Composable
private fun resolveIsDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

/**
 * 首帧窗口底色（ARGB）：与 [ExifBoxTheme] 各引擎实际页面底色同源，
 * 供 `MainActivity.updateEdgeToEdge` 设置启动窗口背景，避免强制明暗时闪一帧反色。
 *
 * Material 首帧不读系统动态取色（用固定蓝色种子），单帧内看不出差异；
 * 使用方不要在 `MainActivity` 里另写一套颜色分支，否则新引擎会漏。
 */
fun appearanceLaunchBackgroundArgb(config: AppearanceConfig, systemDark: Boolean): Int {
    val isDark = when (config.mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }
    return when {
        config.style.isMaterial -> buildMaterialColorScheme(
            seedColor = AppearanceConfig.BLUE_SEED_COLOR,
            isDark = isDark,
            paletteStyle = config.paletteStyle,
            colorSpec = config.colorSpec,
        ).surfaceContainer.toArgb()

        config.style.isCoui && isDark -> 0xFF000000.toInt()
        config.style.isCoui -> 0xFFF2F2F2.toInt()
        isDark -> 0xFF242424.toInt()
        else -> 0xFFFFFFFF.toInt()
    }
}

internal fun MaterialColorScheme.toMiuixColors(isDark: Boolean): MiuixColors {
    val disabledBg = onSurface.copy(alpha = 0.12f)
    val disabledFg = onSurface.copy(alpha = 0.38f)
    return if (isDark) {
        miuixDarkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primary,
            onPrimaryVariant = onPrimary,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            disabledPrimary = disabledBg,
            disabledOnPrimary = disabledFg,
            disabledPrimaryButton = disabledBg,
            disabledOnPrimaryButton = disabledFg,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryVariant = secondaryContainer,
            disabledSecondaryVariant = disabledBg,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = surfaceContainer,
            onBackground = onSurface,
            onBackgroundVariant = onSurfaceVariant,
            surface = surfaceContainer,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceSecondary = onSurfaceVariant,
            onSurfaceVariantSummary = onSurfaceVariant,
            onSurfaceVariantActions = onSurfaceVariant,
            disabledOnSurface = disabledFg,
            surfaceContainer = surfaceBright,
            onSurfaceContainer = onSurface,
            onSurfaceContainerVariant = onSurfaceVariant,
            surfaceContainerHigh = surfaceContainerHigh,
            onSurfaceContainerHigh = onSurface,
            surfaceContainerHighest = surfaceContainerHighest,
            onSurfaceContainerHighest = onSurface,
            outline = outline,
            dividerLine = outlineVariant,
            windowDimming = scrim.copy(alpha = 0.32f),
            sliderBackground = surfaceContainerHighest,
        )
    } else {
        miuixLightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primary,
            onPrimaryVariant = onPrimary,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            disabledPrimary = disabledBg,
            disabledOnPrimary = disabledFg,
            disabledPrimaryButton = disabledBg,
            disabledOnPrimaryButton = disabledFg,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryVariant = secondaryContainer,
            disabledSecondaryVariant = disabledBg,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = surfaceContainer,
            onBackground = onSurface,
            onBackgroundVariant = onSurfaceVariant,
            surface = surfaceContainer,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceSecondary = onSurfaceVariant,
            onSurfaceVariantSummary = onSurfaceVariant,
            onSurfaceVariantActions = onSurfaceVariant,
            disabledOnSurface = disabledFg,
            surfaceContainer = surfaceBright,
            onSurfaceContainer = onSurface,
            onSurfaceContainerVariant = onSurfaceVariant,
            surfaceContainerHigh = surfaceContainerHigh,
            onSurfaceContainerHigh = onSurface,
            surfaceContainerHighest = surfaceContainerHighest,
            onSurfaceContainerHighest = onSurface,
            outline = outline,
            dividerLine = outlineVariant,
            windowDimming = scrim.copy(alpha = 0.32f),
            sliderBackground = surfaceContainerHighest,
        )
    }
}

internal fun MaterialTypography.toMiuixTextStyles(): MiuixTextStyles = MiuixTextStyles(
    main = bodyLarge,
    paragraph = bodyLarge,
    body1 = bodyLarge,
    body2 = bodyMedium,
    button = labelLarge,
    footnote1 = bodySmall,
    footnote2 = labelSmall,
    headline1 = titleMedium,
    headline2 = titleSmall,
    subtitle = bodyMedium,
    title1 = headlineLarge,
    title2 = headlineMedium,
    title3 = headlineSmall,
    title4 = titleLarge,
)


internal fun buildCouiMonetColors(
    seedColor: Color,
    isDark: Boolean,
    paletteStyle: AppPaletteStyle = AppPaletteStyle.TONAL_SPOT,
    colorSpec: AppColorSpec = AppColorSpec.SPEC_2025,
): CouiColors {
    val md3 = buildMaterialColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        paletteStyle = paletteStyle,
        colorSpec = colorSpec,
    )
    // 只写一份角色映射：先按明暗取 COUI 默认方案，再统一覆盖成 Monet 角色。
    // 原先 light/dark 两个分支各写一遍完全相同的参数清单，改一处很容易漏掉另一处。
    // 表面 token 一并覆盖（background / surfaceWithCard / bar / bottomBar / cardBackground），
    // 否则 CouiCard 等组件会读 COUI 的硬编码默认白/灰，在 Monet 下与着色后的页面出现色差。
    return (if (isDark) couiDarkColorScheme() else couiLightColorScheme()).copy(
        primary = md3.primary,
        onPrimary = md3.onPrimary,
        primaryText = md3.primary,
        labelTheme = md3.primary,
        link = md3.primary,
        secondary = md3.secondary,
        secondaryVariant = md3.secondaryContainer,
        secondaryButton = md3.secondaryContainer,
        containerTheme = md3.primaryContainer,
        labelOnColor = md3.onPrimaryContainer,
        error = md3.error,
        onError = md3.onError,
        errorTextBg = md3.errorContainer,
        background = md3.surface,
        backgroundWithCard = md3.surfaceContainer,
        surfaceWithCard = md3.surfaceContainer,
        bar = md3.surfaceContainerLowest,
        bottomBar = md3.surfaceContainerLowest,
        card = md3.surfaceBright,
        cardBackground = md3.surfaceBright,
        surface = md3.surfaceContainerHigh,
        surfaceContainerHighest = md3.surfaceContainerHighest,
        labelPrimary = md3.onSurface,
        labelPrimaryVariant = md3.onSurfaceVariant,
        labelSecondary = md3.onSurfaceVariant,
        outline = md3.outline,
        divider = md3.outlineVariant,
    )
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
