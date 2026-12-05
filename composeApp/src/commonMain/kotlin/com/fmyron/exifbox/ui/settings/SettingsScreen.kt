package com.fmyron.exifbox.ui.settings

import com.fmyron.exifbox.i18n.strings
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
import com.fmyron.exifbox.domain.SaveModePreference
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
 * 设置页：照片选择器模式、媒体管理权限、主题与「关于」入口。
 */
@Composable
fun SettingsScreen(
    appVersion: String,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
    photoPickerMode: PhotoPickerMode? = null,
    onPhotoPickerModeChange: ((PhotoPickerMode) -> Unit)? = null,
    mediaManagementOptions: MediaManagementOptions? = null,
    saveModePreference: SaveModePreference = SaveModePreference.ASK_EVERY_TIME,
    onSaveModePreferenceChange: (SaveModePreference) -> Unit = {},
    appearanceConfig: AppearanceConfig = AppearanceConfig(),
    onAppearanceChange: (AppearanceConfig) -> Unit = {},
) {
    val s = strings()
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = s.settings,
                    largeTitle = s.settings,
                    color = topBarContainerColor(backdrop),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = s.back,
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
                val showPicker = photoPickerMode != null && onPhotoPickerModeChange != null
                item {
                    val savePrefModes = listOf(
                        SaveModePreference.MODIFY_ORIGINAL,
                        SaveModePreference.SAVE_AS_NEW,
                        SaveModePreference.ASK_EVERY_TIME,
                    )
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        if (showPicker) {
                            val pickerModes = listOf(
                                PhotoPickerMode.SYSTEM,
                                PhotoPickerMode.DOCUMENTS,
                                PhotoPickerMode.APPLICATION,
                            )
                            val pickerSummary = when (photoPickerMode) {
                                PhotoPickerMode.SYSTEM -> s.pickerSystemSummary
                                PhotoPickerMode.DOCUMENTS -> s.pickerDocumentsSummary
                                PhotoPickerMode.APPLICATION -> s.pickerAppSummary
                            }
                            OverlayDropdownPreference(
                                items = listOf(s.pickerSystemName, s.pickerDocumentsName, s.pickerAppName),
                                selectedIndex = pickerModes.indexOf(photoPickerMode).coerceAtLeast(0),
                                title = s.pickerSettingTitle,
                                summary = pickerSummary,
                                showValue = true,
                                onSelectedIndexChange = { index ->
                                    onPhotoPickerModeChange(pickerModes[index])
                                },
                            )
                        }
                        if (mediaManagementOptions != null) {
                            ArrowPreference(
                                title = s.mediaManagementTitle,
                                summary = if (mediaManagementOptions.isGranted) {
                                    s.mediaManagementGrantedSummary
                                } else {
                                    s.mediaManagementUngrantedSummary
                                },
                                endActions = {
                                    Text(
                                        text = if (mediaManagementOptions.isGranted) s.mediaManagementGrantedState else s.mediaManagementUngrantedState,
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = mediaManagementOptions.onOpenSettings,
                            )
                        }
                        OverlayDropdownPreference(
                            items = listOf(s.saveModeModifyOriginal, s.saveModeSaveAsNew, s.saveModeAskEveryTime),
                            selectedIndex = savePrefModes.indexOf(saveModePreference).coerceAtLeast(0),
                            title = s.saveModeSettingTitle,
                            showValue = true,
                            onSelectedIndexChange = { index ->
                                onSaveModePreferenceChange(savePrefModes[index])
                            },
                        )
                    }
                }

                item {
                    val styleOptions = listOf(ThemeStyle.MIUIX, ThemeStyle.MONET)
                    val modeOptions = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                    SmallTitle(text = s.settingsSectionTheme)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        OverlayDropdownPreference(
                            items = listOf(s.styleMiuix, s.styleMiuixMonet),
                            selectedIndex = styleOptions.indexOf(appearanceConfig.style).coerceAtLeast(0),
                            title = s.settingsUiStyleTitle,
                            showValue = true,
                            onSelectedIndexChange = { index ->
                                onAppearanceChange(appearanceConfig.copy(style = styleOptions[index]))
                            },
                        )
                        OverlayDropdownPreference(
                            items = listOf(s.themeFollowSystem, s.themeLight, s.themeDark),
                            selectedIndex = modeOptions.indexOf(appearanceConfig.mode).coerceAtLeast(0),
                            title = s.settingsThemeTitle,
                            showValue = true,
                            onSelectedIndexChange = { index ->
                                onAppearanceChange(appearanceConfig.copy(mode = modeOptions[index]))
                            },
                        )
                        SwitchPreference(
                            title = s.settingsBlurTitle,
                            summary = s.settingsBlurSummary,
                            checked = appearanceConfig.enableBlur,
                            onCheckedChange = { enabled ->
                                onAppearanceChange(appearanceConfig.copy(enableBlur = enabled))
                            },
                        )
                        SwitchPreference(
                            title = s.settingsPredictiveBackTitle,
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
                    SmallTitle(text = s.settingsSectionOther)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        ArrowPreference(
                            title = s.about,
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
