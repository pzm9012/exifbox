package com.fmyron.exifbox.ui.components

import androidx.compose.runtime.Composable
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.theme.AppIconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏统一的返回按钮：随主题自动切换 COUI / Miuix 原生 IconButton。
 * 抽取自 8 个 Screen 逐字重复的 `navigationIcon` 样板，调整图标或无障碍文案只改这里。
 */
@Composable
fun BackNavigationIcon(
    onBack: () -> Unit,
    enabled: Boolean = true,
    contentDescription: String = strings().back,
) {
    AppIconButton(onClick = onBack, enabled = enabled) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}
