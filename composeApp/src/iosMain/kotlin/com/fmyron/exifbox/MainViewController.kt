package com.fmyron.exifbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import com.fmyron.exifbox.app.ExifEditorApp
import com.fmyron.exifbox.domain.SaveModePreferenceDefaults
import com.fmyron.exifbox.picker.IosPhotoPicker
import com.fmyron.exifbox.platform.IosBackgroundTaskGuard
import com.fmyron.exifbox.platform.IosExifRepository
import com.fmyron.exifbox.platform.IosHistoryStore
import com.fmyron.exifbox.share.IosSharedImportBridge
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.AppearanceDefaults
import com.fmyron.exifbox.ui.settings.AppearanceOptions
import com.fmyron.exifbox.ui.settings.SaveModePreferenceOptions
import com.fmyron.exifbox.ui.theme.AppToast
import com.fmyron.exifbox.ui.theme.ExifBoxTheme
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.coroutines.delay
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

/** iOS 侧外观配置键；与 Android 分开命名，避免两端共享 UserDefaults/SharedPreferences 语义混淆。 */
private const val KEY_THEME_STYLE = "theme_style"
private const val KEY_THEME_MODE = "theme_mode"
private const val KEY_ENABLE_MONET = "enable_monet"
private const val KEY_DYNAMIC_COLOR = "dynamic_color"
private const val KEY_PALETTE_STYLE = "palette_style"
private const val KEY_COLOR_SPEC = "color_spec"
private const val KEY_ENABLE_BLUR = "enable_blur"
private const val KEY_ENABLE_PREDICTIVE_BACK = "enable_predictive_back"
private const val KEY_SAVE_MODE_PREFERENCE = "save_mode_preference"

/**
 * 读取 iOS 侧外观配置。
 * `boolForKey` 对缺失键返回 false，因此开关类必须先用 `objectForKey` 判断「有没有存过」。
 */
private fun loadAppearanceConfig(defaults: NSUserDefaults): AppearanceConfig {
    val rawStyle = defaults.stringForKey(KEY_THEME_STYLE)
    val enableMonet = if (defaults.objectForKey(KEY_ENABLE_MONET) == null) {
        AppearanceDefaults.legacyMonetEnabled(rawStyle)
    } else {
        defaults.boolForKey(KEY_ENABLE_MONET)
    }
    val dynamicColor = if (defaults.objectForKey(KEY_DYNAMIC_COLOR) == null) {
        AppearanceDefaults.legacyDynamicColor(rawStyle)
    } else {
        defaults.boolForKey(KEY_DYNAMIC_COLOR)
    }
    return AppearanceConfig(
        style = AppearanceDefaults.decodeStyle(rawStyle),
        mode = AppearanceDefaults.decodeMode(defaults.stringForKey(KEY_THEME_MODE)),
        enableMonet = enableMonet,
        dynamicColor = dynamicColor,
        paletteStyle = AppearanceDefaults.decodePaletteStyle(defaults.stringForKey(KEY_PALETTE_STYLE)),
        colorSpec = AppearanceDefaults.decodeColorSpec(defaults.stringForKey(KEY_COLOR_SPEC)),
        enableBlur = if (defaults.objectForKey(KEY_ENABLE_BLUR) == null) {
            true
        } else {
            defaults.boolForKey(KEY_ENABLE_BLUR)
        },
        enablePredictiveBack = if (defaults.objectForKey(KEY_ENABLE_PREDICTIVE_BACK) == null) {
            true
        } else {
            defaults.boolForKey(KEY_ENABLE_PREDICTIVE_BACK)
        },
    )
}

private fun saveAppearanceConfig(defaults: NSUserDefaults, config: AppearanceConfig) {
    defaults.setObject(AppearanceDefaults.encodeStyle(config.style), forKey = KEY_THEME_STYLE)
    defaults.setObject(AppearanceDefaults.encodeMode(config.mode), forKey = KEY_THEME_MODE)
    defaults.setBool(config.enableMonet, forKey = KEY_ENABLE_MONET)
    defaults.setBool(config.dynamicColor, forKey = KEY_DYNAMIC_COLOR)
    defaults.setObject(AppearanceDefaults.encodePaletteStyle(config.paletteStyle), forKey = KEY_PALETTE_STYLE)
    defaults.setObject(AppearanceDefaults.encodeColorSpec(config.colorSpec), forKey = KEY_COLOR_SPEC)
    defaults.setBool(config.enableBlur, forKey = KEY_ENABLE_BLUR)
    defaults.setBool(config.enablePredictiveBack, forKey = KEY_ENABLE_PREDICTIVE_BACK)
}

/**
 * iOS 端 ComposeUIViewController 入口（供 SwiftUI UIViewControllerRepresentable 直接调用）。
 * 默认挂载 PHPickerViewController 桥接器；App Group 分享导入统一由
 * `IosSharedImportBridge` 的 StateFlow 承接，不再走启动参数注入。
 */
/** 无参重载供 Swift 侧 `MainViewControllerKt.MainViewController()` 直接调用（K/N 导出 ObjC 不保留默认参数）。 */
fun MainViewController(): UIViewController = MainViewController(photoPicker = IosPhotoPicker())

fun MainViewController(photoPicker: PlatformPhotoPicker = IosPhotoPicker()): UIViewController {
    val repository = IosExifRepository()
    val historyStore = IosHistoryStore()
    val backgroundTaskGuard = IosBackgroundTaskGuard()
    val appVersion = NSBundle.mainBundle
        .objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
        ?: "0.1.0"
    return ComposeUIViewController {
        val incomingEvent by IosSharedImportBridge.sharedImportEvents.collectAsState(initial = null)
        val userDefaults = remember { NSUserDefaults.standardUserDefaults }
        var showWelcome by remember {
            mutableStateOf(!userDefaults.boolForKey("welcome_dialog_shown"))
        }
        var appearance by remember {
            mutableStateOf(loadAppearanceConfig(userDefaults))
        }
        var saveModePreference by remember {
            mutableStateOf(
                SaveModePreferenceDefaults.decode(userDefaults.stringForKey(KEY_SAVE_MODE_PREFERENCE)),
            )
        }
        val toastMessage = remember { mutableStateOf<String?>(null) }
        val toastSequence = remember { mutableStateOf(0) }
        // 稳定回调：每次重组不换 lambda，避免 ExifEditorApp 因参数变化被跳过失效
        val showToast = remember {
            { message: String ->
                toastMessage.value = message
                toastSequence.value += 1
            }
        }
        LaunchedEffect(toastSequence.value) {
            if (toastMessage.value != null) {
                delay(2200L)
                toastMessage.value = null
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            ExifEditorApp(
                repository = repository,
                photoPicker = photoPicker,
                historyStore = historyStore,
                backgroundTaskGuard = backgroundTaskGuard,
                sharedImportEvent = incomingEvent,
                // 真正加载完才确认：进程在加载前退出时文件不会被写进去重名单，下次启动还能补收
                onSharedImportHandled = { assets ->
                    IosSharedImportBridge.acknowledgeHandled(assets.map { it.uriOrPath })
                },
                saveModePreferenceOptions = SaveModePreferenceOptions(
                    preference = saveModePreference,
                    onPreferenceChange = { pref ->
                        saveModePreference = pref
                        userDefaults.setObject(
                            SaveModePreferenceDefaults.encode(pref),
                            forKey = KEY_SAVE_MODE_PREFERENCE,
                        )
                    },
                ),
                appearanceOptions = AppearanceOptions(
                    config = appearance,
                    onConfigChange = { next ->
                        appearance = next
                        saveAppearanceConfig(userDefaults, next)
                    },
                ),
                onShowToast = showToast,
                showWelcomeDialog = showWelcome,
                onDismissWelcomeDialog = {
                    showWelcome = false
                    userDefaults.setBool(true, forKey = "welcome_dialog_shown")
                },
                appVersion = appVersion,
            )
            toastMessage.value?.let { msg ->
                ExifBoxTheme(appearance = appearance) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        AppToast(
                            message = msg,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                        )
                    }
                }
            }
        }
    }
}
