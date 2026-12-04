package com.fmyron.exifbox.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PhotoPickerMode
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置页：照片选择器模式与「关于」入口，后续主题、默认保存方式等设置项加在这里。
 */
@Composable
fun SettingsScreen(
    appVersion: String,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
    photoPickerMode: PhotoPickerMode? = null,
    onPhotoPickerModeChange: ((PhotoPickerMode) -> Unit)? = null,
) {
    val scrollBehavior = MiuixScrollBehavior()

    Scaffold(
        topBar = {
            TopAppBar(
                title = "设置",
                largeTitle = "设置",
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 8.dp,
            ),
        ) {
            if (photoPickerMode != null && onPhotoPickerModeChange != null) {
                item {
                    val pickerModes = listOf(
                        PhotoPickerMode.SYSTEM,
                        PhotoPickerMode.DOCUMENTS,
                        PhotoPickerMode.APPLICATION,
                    )
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        OverlayDropdownPreference(
                            items = listOf("系统照片选择器", "系统文件选择器", "应用内相册"),
                            selectedIndex = pickerModes.indexOf(photoPickerMode).coerceAtLeast(0),
                            title = "照片选择器",
                            showValue = true,
                            onSelectedIndexChange = { index ->
                                onPhotoPickerModeChange(pickerModes[index])
                            },
                        )
                    }
                }
            }

            item {
                // SmallTitle 使用 Miuix 默认 insideMargin(28dp, 8dp)，卡片自身 12dp + 内部 16dp，
                // 标题与卡片正文都落在 28dp 处；卡片底部 12dp 形成 Miuix 默认的分组间距。
                SmallTitle(text = "其他")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = "关于",
                        endActions = {
                            Text(
                                text = "v$appVersion",
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        },
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }
}
