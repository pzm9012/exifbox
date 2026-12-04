package com.app.exif

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.app.exif.app.ExifEditorApp
import com.app.exif.domain.PhotoAssetRef
import com.app.exif.domain.SharedImportEvent
import com.app.exif.picker.IosPhotoPicker
import com.app.exif.platform.IosExifRepository
import com.app.exif.share.IosSharedImportBridge
import com.app.exif.ui.workbench.PlatformPhotoPicker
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
        )
    }
}
