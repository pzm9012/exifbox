package com.fmyron.exifbox.ui.components

import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.runtime.Composable
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.theme.AppIconButton
import com.fmyron.exifbox.ui.theme.LocalThemeStyle
import com.fmyron.exifbox.ui.theme.MaterialAppBackIconButton
import com.fmyron.exifbox.ui.theme.MaterialRoundedIcons
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏统一的返回按钮：随主题自动切换 Material 3 Expressive（带圆底托）/ COUI / Miuix 原生样式与图标。
 */
@Composable
fun BackNavigationIcon(
    onBack: () -> Unit,
    enabled: Boolean = true,
    contentDescription: String = strings().back,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppBackIconButton(onClick = onBack, enabled = enabled) {
            MaterialIcon(
                imageVector = MaterialRoundedIcons.ArrowBack,
                contentDescription = contentDescription,
            )
        }
    } else {
        AppIconButton(onClick = onBack, enabled = enabled) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.disabledOnSurface
                },
            )
        }
    }
}
