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
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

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
        ExifEditorApp(
            repository = repository,
            photoPicker = photoPicker,
            sharedImportEvent = incomingEvent,
            showWelcomeDialog = showWelcome,
            onDismissWelcomeDialog = {
                showWelcome = false
                userDefaults.setBool(true, forKey = "welcome_dialog_shown")
            },
            appVersion = appVersion,
        )
    }
}
