package com.fmyron.exifbox.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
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
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

/**
 * 设置页：照片选择器模式、主题与「关于」入口。
 */
@Composable
fun SettingsScreen(
    appVersion: String,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
    photoPickerMode: PhotoPickerMode? = null,
    onPhotoPickerModeChange: ((PhotoPickerMode) -> Unit)? = null,
    appearanceConfig: AppearanceConfig = AppearanceConfig(),
    onAppearanceChange: (AppearanceConfig) -> Unit = {},
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = "设置",
                    largeTitle = "设置",
                    color = topBarContainerColor(backdrop),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = "返回",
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
                .applyTopBarBackdrop(backdrop),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = null,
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
                                items = listOf("系统照片选择器", "系统文件选择器", "应用内置选择器"),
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
                    val styleOptions = listOf(ThemeStyle.MIUIX, ThemeStyle.MONET)
                    val modeOptions = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                    SmallTitle(text = "主题")
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        OverlayDropdownPreference(
                            items = listOf("Miuix", "Miuix（Monet 颜色）"),
                            selectedIndex = styleOptions.indexOf(appearanceConfig.style).coerceAtLeast(0),
                            title = "界面风格",
                            showValue = true,
                            onSelectedIndexChange = { index ->
                                onAppearanceChange(appearanceConfig.copy(style = styleOptions[index]))
                            },
                        )
                        OverlayDropdownPreference(
                            items = listOf("跟随系统", "浅色", "深色"),
                            selectedIndex = modeOptions.indexOf(appearanceConfig.mode).coerceAtLeast(0),
                            title = "主题",
                            showValue = true,
                            onSelectedIndexChange = { index ->
                                onAppearanceChange(appearanceConfig.copy(mode = modeOptions[index]))
                            },
                        )
                        SwitchPreference(
                            title = "模糊",
                            summary = "启用顶栏的模糊效果",
                            checked = appearanceConfig.enableBlur,
                            onCheckedChange = { enabled ->
                                onAppearanceChange(appearanceConfig.copy(enableBlur = enabled))
                            },
                        )
                        SwitchPreference(
                            title = "预测性返回手势",
                            checked = appearanceConfig.enablePredictiveBack,
                            onCheckedChange = { enabled ->
                                onAppearanceChange(appearanceConfig.copy(enablePredictiveBack = enabled))
                            },
                        )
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
                                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            },
                            onClick = onOpenAbout,
                        )
                    }
                }
            }
        }
    }
}
