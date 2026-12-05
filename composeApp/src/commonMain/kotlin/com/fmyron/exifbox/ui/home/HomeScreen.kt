package com.fmyron.exifbox.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.SelectPhotosCard
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppDropdownMenuItem
import com.fmyron.exifbox.ui.theme.AppIconButton
import com.fmyron.exifbox.ui.theme.AppMoreIcon
import com.fmyron.exifbox.ui.theme.AppOverlayIconDropdownMenu
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.WorldClock
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页：应用入口，只负责选图与二级入口。 */
@Composable
fun HomeScreen(
    onPickPhotos: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val s = strings()
    val backdrop = rememberTopBarBackdrop()

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = "ExifBox",
                    largeTitle = "ExifBox",
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    actions = {
                        AppIconButton(onClick = onOpenHistory) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.WorldClock),
                                contentDescription = s.historyTitle,
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        AppOverlayIconDropdownMenu(
                            items = listOf(
                                AppDropdownMenuItem(text = s.settings, onClick = onOpenSettings),
                            ),
                        ) {
                            AppMoreIcon(
                                contentDescription = s.more,
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop)
                .padding(paddingValues),
            contentAlignment = Alignment.Center,
        ) {
            SelectPhotosCard(
                onPickPhotos = onPickPhotos,
                modifier = Modifier.padding(horizontal = appCardHorizontalPadding()),
            )
        }
    }
}
