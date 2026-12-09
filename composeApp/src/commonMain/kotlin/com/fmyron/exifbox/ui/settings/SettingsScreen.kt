package com.fmyron.exifbox.ui.settings

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppArrowPreference
import com.fmyron.exifbox.ui.theme.AppCardListGroup
import com.fmyron.exifbox.ui.theme.AppOverlayDropdownPreference
import com.fmyron.exifbox.ui.theme.AppPreferenceEndValueText
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppSmallTitle
import com.fmyron.exifbox.ui.theme.AppSwitchPreference
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior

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
    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.settings,
                    largeTitle = s.settings,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackNavigationIcon(onBack) },
                )
            }
        },
    ) { paddingValues ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
            val (contentStart, contentEnd) = responsiveHorizontalContentPadding(paddingValues, maxWidth)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .appOverScrollVertical(scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = rememberAppOverscrollEffect(),
                contentPadding = PaddingValues(
                    start = contentStart,
                    end = contentEnd,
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
                    AppCardListGroup(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                    ) {
                        if (showPicker) {
                            item {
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
                                AppOverlayDropdownPreference(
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
                        }
                        if (mediaManagementOptions != null) {
                            item {
                                AppArrowPreference(
                                    title = s.mediaManagementTitle,
                                    summary = if (mediaManagementOptions.isGranted) {
                                        s.mediaManagementGrantedSummary
                                    } else {
                                        s.mediaManagementUngrantedSummary
                                    },
                                    endActions = {
                                        AppPreferenceEndValueText(
                                            text = if (mediaManagementOptions.isGranted) s.mediaManagementGrantedState else s.mediaManagementUngrantedState,
                                        )
                                    },
                                    onClick = mediaManagementOptions.onOpenSettings,
                                )
                            }
                        }
                        item {
                            AppOverlayDropdownPreference(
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
                }

                item {
                    val styleOptions = listOf(ThemeStyle.MIUIX, ThemeStyle.MATERIAL, ThemeStyle.COUI)
                    val modeOptions = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                    val paletteOptions = AppPaletteStyle.entries
                    val specOptions = AppColorSpec.entries
                    AppSmallTitle(text = s.settingsSectionTheme)
                    AppCardListGroup(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                    ) {
                        item {
                            AppOverlayDropdownPreference(
                                items = listOf(s.styleMiuix, s.styleMaterial, s.styleCoui),
                                selectedIndex = styleOptions.indexOf(appearanceConfig.style).coerceAtLeast(0),
                                title = s.settingsUiStyleTitle,
                                showValue = true,
                                onSelectedIndexChange = { index ->
                                    onAppearanceChange(appearanceConfig.copy(style = styleOptions[index]))
                                },
                            )
                        }
                        item {
                            AppOverlayDropdownPreference(
                                items = listOf(s.themeFollowSystem, s.themeLight, s.themeDark),
                                selectedIndex = modeOptions.indexOf(appearanceConfig.mode).coerceAtLeast(0),
                                title = s.settingsThemeTitle,
                                showValue = true,
                                onSelectedIndexChange = { index ->
                                    onAppearanceChange(appearanceConfig.copy(mode = modeOptions[index]))
                                },
                            )
                        }
                        if (!appearanceConfig.style.isMaterial) {
                            item {
                                AppSwitchPreference(
                                    title = s.settingsEnableMonetTitle,
                                    checked = appearanceConfig.enableMonet,
                                    onCheckedChange = { enabled ->
                                        onAppearanceChange(appearanceConfig.copy(enableMonet = enabled))
                                    },
                                )
                            }
                        }
                        if (appearanceConfig.usesMonetPalette) {
                            item {
                                AppSwitchPreference(
                                    title = s.settingsDynamicColorTitle,
                                    checked = appearanceConfig.dynamicColor,
                                    onCheckedChange = { enabled ->
                                        onAppearanceChange(appearanceConfig.copy(dynamicColor = enabled))
                                    },
                                )
                            }
                            item {
                                AppOverlayDropdownPreference(
                                    items = paletteOptions.map { it.displayName },
                                    selectedIndex = paletteOptions.indexOf(appearanceConfig.paletteStyle).coerceAtLeast(0),
                                    title = s.settingsPaletteStyleTitle,
                                    showValue = true,
                                    onSelectedIndexChange = { index ->
                                        onAppearanceChange(appearanceConfig.copy(paletteStyle = paletteOptions[index]))
                                    },
                                )
                            }
                            item {
                                AppOverlayDropdownPreference(
                                    items = specOptions.map { it.displayName },
                                    selectedIndex = specOptions.indexOf(appearanceConfig.colorSpec).coerceAtLeast(0),
                                    title = s.settingsColorSpecTitle,
                                    showValue = true,
                                    onSelectedIndexChange = { index ->
                                        onAppearanceChange(appearanceConfig.copy(colorSpec = specOptions[index]))
                                    },
                                )
                            }
                        }
                        item {
                            AppSwitchPreference(
                                title = s.settingsBlurTitle,
                                summary = s.settingsBlurSummary,
                                checked = appearanceConfig.enableBlur,
                                onCheckedChange = { enabled ->
                                    onAppearanceChange(appearanceConfig.copy(enableBlur = enabled))
                                },
                            )
                        }
                        item {
                            AppSwitchPreference(
                                title = s.settingsPredictiveBackTitle,
                                checked = appearanceConfig.enablePredictiveBack,
                                onCheckedChange = { enabled ->
                                    onAppearanceChange(appearanceConfig.copy(enablePredictiveBack = enabled))
                                },
                            )
                        }
                    }
                }

                item {
                    AppSmallTitle(text = s.settingsSectionOther)
                    AppCardListGroup(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                    ) {
                        item {
                            AppArrowPreference(
                                title = s.about,
                                endActions = {
                                    AppPreferenceEndValueText(text = "v$appVersion")
                                },
                                onClick = onOpenAbout,
                            )
                        }
                    }
                }
            }
        }
    }
}
