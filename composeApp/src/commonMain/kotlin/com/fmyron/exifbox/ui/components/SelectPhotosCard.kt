package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.theme.AppButton
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.LocalThemeStyle
import com.fmyron.exifbox.ui.theme.MaterialRoundedIcons
import com.fmyron.exifbox.ui.theme.appCardCornerRadius
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页/空态的统一选图入口。
 *
 * 三套引擎共用同一段「标题 + 说明 + 按钮」结构（[SelectPhotosCardContent]），
 * 只有容器、文字样式与按钮外观按风格替换，避免同一份信息结构写两遍。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SelectPhotosCard(
    onPickPhotos: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = strings()
    if (LocalThemeStyle.current.isMaterial) {
        val buttonHeight = ButtonDefaults.MediumContainerHeight
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(appCardCornerRadius()),
            color = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            SelectPhotosCardContent(
                titleStyle = MaterialTheme.typography.titleLarge,
                titleWeight = FontWeight.SemiBold,
                summaryStyle = MaterialTheme.typography.bodyMedium,
                titleColor = MaterialTheme.colorScheme.onSurface,
                summaryColor = MaterialTheme.colorScheme.onSurfaceVariant,
                spacing = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Button(
                    onClick = onPickPhotos,
                    shapes = ButtonDefaults.shapesFor(buttonHeight),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = buttonHeight),
                    contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
                ) {
                    MaterialIcon(
                        imageVector = MaterialRoundedIcons.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(ButtonDefaults.iconSizeFor(buttonHeight)),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(buttonHeight)))
                    Text(
                        text = s.selectPhotosButton,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        return
    }

    AppCard(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        SelectPhotosCardContent(
            titleStyle = MiuixTheme.textStyles.title4,
            titleWeight = FontWeight.Medium,
            summaryStyle = MiuixTheme.textStyles.body2,
            titleColor = MiuixTheme.colorScheme.onSurface,
            summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            spacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AppButton(
                onClick = onPickPhotos,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = s.selectPhotosButton,
                        style = MiuixTheme.textStyles.button,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

/** 选图卡片的共享内容骨架：标题、说明与由调用方提供的按钮槽位。 */
@Composable
private fun SelectPhotosCardContent(
    titleStyle: TextStyle,
    titleWeight: FontWeight,
    summaryStyle: TextStyle,
    titleColor: Color,
    summaryColor: Color,
    spacing: Dp,
    modifier: Modifier = Modifier,
    button: @Composable () -> Unit,
) {
    val s = strings()
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        Text(
            text = s.selectPhotosCardTitle,
            style = titleStyle,
            fontWeight = titleWeight,
            color = titleColor,
        )
        Text(
            text = s.selectPhotosCardSummary,
            style = summaryStyle,
            color = summaryColor,
        )
        button()
    }
}
