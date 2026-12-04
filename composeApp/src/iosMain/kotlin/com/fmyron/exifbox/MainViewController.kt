package com.fmyron.exifbox

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.fmyron.exifbox.app.ExifEditorApp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.picker.IosPhotoPicker
import com.fmyron.exifbox.platform.IosExifRepository
import com.fmyron.exifbox.share.IosSharedImportBridge
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController

/**
 * iOS 端 ComposeUIViewController 无参入口（供 SwiftUI UIViewControllerRepresentable 直接调用）。
 */
fun MainViewController(): UIViewController = MainViewController(
    photoPicker = IosPhotoPicker(),
    initialSharedAssets = emptyList(),
)

/**
 * iOS 端 ComposeUIViewController 入口。
 * 默认挂载 PHPickerViewController 桥接器与 App Group Share Extension 导入事件流。
 */
fun MainViewController(
    photoPicker: PlatformPhotoPicker = IosPhotoPicker(),
    initialSharedAssets: List<PhotoAssetRef> = emptyList(),
): UIViewController {
    val repository = IosExifRepository()
    val appVersion = NSBundle.mainBundle
        .objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
        ?: "0.1.0"
    return ComposeUIViewController {
        val incomingEvent by IosSharedImportBridge.sharedImportEvents.collectAsState()
        val initialEvent = remember(initialSharedAssets) {
            if (initialSharedAssets.isNotEmpty()) {
                SharedImportEvent(eventId = 0L, assets = initialSharedAssets)
            } else {
                null
            }
        }
        ExifEditorApp(
            repository = repository,
            photoPicker = photoPicker,
            sharedImportEvent = incomingEvent ?: initialEvent,
            appVersion = appVersion,
        )
    }
}
