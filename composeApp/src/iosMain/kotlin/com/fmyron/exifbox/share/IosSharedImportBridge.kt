@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.share

import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Foundation.NSUserDefaults

/**
 * 分享扩展把图片拷进 App Group 的 `SharedImports/`，主 App 从这里取。
 *
 * 两条入口：
 * 1. 扩展用 `exifbox://import?files=...` 拉起主 App（[handleIncomingUrl]）；
 * 2. 拉起失败、或用户事后手动打开 App 时，主 App 启动/回前台扫描队列补收（[scanPendingImports]）。
 *
 * 目录里的文件不能立刻删（编辑器还要读它做另存），所以用 NSUserDefaults 记录「已接收」名单，
 * 名单超过上限后按先进先出删除旧文件，避免 App Group 体积无限增长。
 */
object IosSharedImportBridge {

    private const val APP_GROUP_ID = "group.com.fmyron.exifbox"
    private const val SHARED_IMPORTS_DIR = "SharedImports"
    private const val HANDLED_FILES_KEY = "shared_import_handled_files"
    private const val MAX_HANDLED_FILES = 100

    private var eventCounter = 0L
    private val _sharedImportEvents = MutableStateFlow<SharedImportEvent?>(null)
    val sharedImportEvents: StateFlow<SharedImportEvent?> = _sharedImportEvents.asStateFlow()

    fun handleIncomingUrl(urlString: String) {
        val components = NSURLComponents.componentsWithString(urlString) ?: return
        if (components.scheme != "exifbox" || components.host != "import") return

        val filesParam = components.queryItems
            ?.filterIsInstance<NSURLQueryItem>()
            ?.firstOrNull { it.name == "files" }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: return

        val fileNames = filesParam.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (fileNames.isEmpty()) return
        // 启动扫描与 URL 回调可能先后都命中同一批文件；已接收过的不再重复投递
        val handled = handledFileNames()
        val newNames = fileNames.filter { it !in handled }
        if (newNames.isEmpty()) return
        rememberHandled(newNames)
        emitEvent(newNames)
    }

    /**
     * 启动 / 回到前台时调用：把队列里尚未接收的文件补进来。
     * 分享扩展的 `openURL` 不受 Apple 支持，失败时也不会通知主 App，这里是唯一的兜底路径。
     */
    fun scanPendingImports() {
        val importsDir = importsDirectory() ?: return
        val dirPath = importsDir.path ?: return
        val allFiles = NSFileManager.defaultManager.subpathsAtPath(dirPath)
            ?.filterIsInstance<String>()
            ?.filter { it.isNotBlank() && !it.contains('/') }
            ?: return
        if (allFiles.isEmpty()) return

        val handled = handledFileNames()
        val pending = allFiles.filter { it !in handled }
        if (pending.isEmpty()) return
        rememberHandled(pending)
        emitEvent(pending)
    }

    private fun emitEvent(fileNames: List<String>) {
        val importsDir = importsDirectory() ?: return
        val assets = fileNames.mapNotNull { fileName ->
            val fileUrl = importsDir.URLByAppendingPathComponent(fileName) ?: return@mapNotNull null
            val path = fileUrl.path ?: return@mapNotNull null
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return@mapNotNull null
            PhotoAssetRef(
                id = path,
                uriOrPath = path,
                fileName = fileName.substringAfter('_', fileName),
                mimeType = guessMimeFromFileName(fileName),
                canModifyOriginal = false,
            )
        }
        if (assets.isEmpty()) return
        eventCounter += 1L
        _sharedImportEvents.value = SharedImportEvent(eventId = eventCounter, assets = assets)
    }

    private fun importsDirectory(): NSURL? {
        val containerUrl = NSFileManager.defaultManager
            .containerURLForSecurityApplicationGroupIdentifier(APP_GROUP_ID)
            ?: return null
        return containerUrl.URLByAppendingPathComponent(SHARED_IMPORTS_DIR, isDirectory = true)
    }

    private fun handledFileNames(): List<String> =
        NSUserDefaults.standardUserDefaults.stringArrayForKey(HANDLED_FILES_KEY)
            ?.filterIsInstance<String>()
            ?: emptyList()

    private fun rememberHandled(fileNames: List<String>) {
        val merged = (handledFileNames() + fileNames).distinct()
        val kept = merged.takeLast(MAX_HANDLED_FILES)
        val evicted = merged.dropLast(MAX_HANDLED_FILES)
        NSUserDefaults.standardUserDefaults.setObject(kept, forKey = HANDLED_FILES_KEY)
        if (evicted.isEmpty()) return
        val importsDir = importsDirectory() ?: return
        evicted.forEach { fileName ->
            val path = importsDir.URLByAppendingPathComponent(fileName)?.path ?: return@forEach
            runCatching { NSFileManager.defaultManager.removeItemAtPath(path, null) }
        }
    }

    private fun guessMimeFromFileName(fileName: String): String =
        ImageFormatCatalog.mimeFromExtension(fileName) ?: "image/jpeg"
}
