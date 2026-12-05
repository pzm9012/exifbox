package com.fmyron.exifbox.ui.components

import androidx.compose.runtime.Composable
import com.fmyron.exifbox.i18n.strings
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏统一的返回按钮：Miuix Back 图标 + 无障碍描述。
 * 抽取自 8 个 Screen 逐字重复的 `navigationIcon` 样板，调整图标或无障碍文案只改这里。
 */
@Composable
fun BackNavigationIcon(
    onBack: () -> Unit,
    enabled: Boolean = true,
    contentDescription: String = strings().back,
) {
    IconButton(onClick = onBack, enabled = enabled) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}
