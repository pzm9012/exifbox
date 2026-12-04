@file:OptIn(ExperimentalForeignApi::class)

package com.app.exif.share

import com.app.exif.domain.PhotoAssetRef
import com.app.exif.domain.SharedImportEvent
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Foundation.NSFileManager
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem

/**
 * 接收来自 iOS Swift 宿主通过 URL Scheme (`exifedit://import?files=...`) 转发的 Share Extension 导入文件。
 */
object IosSharedImportBridge {

    private const val APP_GROUP_ID = "group.com.app.exif.editor"
    private const val SHARED_IMPORTS_DIR = "SharedImports"

    private var eventCounter = 0L
    private val _sharedImportEvents = MutableStateFlow<SharedImportEvent?>(null)
    val sharedImportEvents: StateFlow<SharedImportEvent?> = _sharedImportEvents.asStateFlow()

    fun handleIncomingUrl(urlString: String) {
        val components = NSURLComponents.componentsWithString(urlString) ?: return
        if (components.scheme != "exifedit" || components.host != "import") return

        val filesParam = components.queryItems
            ?.filterIsInstance<NSURLQueryItem>()
            ?.firstOrNull { it.name == "files" }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: return

        val containerUrl = NSFileManager.defaultManager
            .containerURLForSecurityApplicationGroupIdentifier(APP_GROUP_ID)
            ?: return
        val importsDir = containerUrl.URLByAppendingPathComponent(SHARED_IMPORTS_DIR, isDirectory = true)
            ?: return

        val fileNames = filesParam.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val assets = fileNames.mapNotNull { name ->
            val fileUrl = importsDir.URLByAppendingPathComponent(name) ?: return@mapNotNull null
            val path = fileUrl.path ?: return@mapNotNull null
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return@mapNotNull null
            PhotoAssetRef(
                id = path,
                uriOrPath = path,
                fileName = name.substringAfter('_', name),
                mimeType = guessMimeFromFileName(name),
                canModifyOriginal = false,
            )
        }

        if (assets.isNotEmpty()) {
            eventCounter += 1L
            _sharedImportEvents.value = SharedImportEvent(
                eventId = eventCounter,
                assets = assets,
            )
        }
    }

    private fun guessMimeFromFileName(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "heic", "heif" -> "image/heic"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "dng" -> "image/x-adobe-dng"
            "arw" -> "image/x-sony-arw"
            "cr2" -> "image/x-canon-cr2"
            "cr3" -> "image/x-canon-cr3"
            else -> "image/jpeg"
        }
    }
}
