package com.fmyron.exifbox

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import com.fmyron.exifbox.app.ExifEditorApp
import com.fmyron.exifbox.picker.IosPhotoPicker
import com.fmyron.exifbox.platform.IosExifRepository
import com.fmyron.exifbox.share.IosSharedImportBridge
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.AppearanceDefaults
import com.fmyron.exifbox.ui.settings.AppearanceOptions
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

/** iOS 侧外观配置键；与 Android 分开命名，避免两端共享 UserDefaults/SharedPreferences 语义混淆。 */
private const val KEY_THEME_STYLE = "theme_style"
private const val KEY_THEME_MODE = "theme_mode"
private const val KEY_ENABLE_BLUR = "enable_blur"
private const val KEY_ENABLE_PREDICTIVE_BACK = "enable_predictive_back"

/**
 * 读取 iOS 侧外观配置。
 * `boolForKey` 对缺失键返回 false，因此开关类必须先用 `objectForKey` 判断「有没有存过」。
 */
private fun loadAppearanceConfig(defaults: NSUserDefaults): AppearanceConfig = AppearanceConfig(
    style = AppearanceDefaults.decodeStyle(defaults.stringForKey(KEY_THEME_STYLE)),
    mode = AppearanceDefaults.decodeMode(defaults.stringForKey(KEY_THEME_MODE)),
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

private fun saveAppearanceConfig(defaults: NSUserDefaults, config: AppearanceConfig) {
    defaults.setObject(AppearanceDefaults.encodeStyle(config.style), forKey = KEY_THEME_STYLE)
    defaults.setObject(AppearanceDefaults.encodeMode(config.mode), forKey = KEY_THEME_MODE)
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
    val appVersion = NSBundle.mainBundle
        .objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
        ?: "0.1.0"
    return ComposeUIViewController {
        val incomingEvent by IosSharedImportBridge.sharedImportEvents.collectAsState()
        val userDefaults = remember { NSUserDefaults.standardUserDefaults }
        var showWelcome by remember {
            mutableStateOf(!userDefaults.boolForKey("welcome_dialog_shown"))
        }
        var appearance by remember {
            mutableStateOf(loadAppearanceConfig(userDefaults))
        }
        ExifEditorApp(
            repository = repository,
            photoPicker = photoPicker,
            sharedImportEvent = incomingEvent,
            appearanceOptions = AppearanceOptions(
                config = appearance,
                onConfigChange = { next ->
                    appearance = next
                    saveAppearanceConfig(userDefaults, next)
                },
            ),
            showWelcomeDialog = showWelcome,
            onDismissWelcomeDialog = {
                showWelcome = false
                userDefaults.setBool(true, forKey = "welcome_dialog_shown")
            },
            appVersion = appVersion,
        )
    }
}
