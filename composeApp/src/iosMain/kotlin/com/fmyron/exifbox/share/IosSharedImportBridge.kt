@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.share

import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeIntervalSince1970

/**
 * 分享扩展把图片拷进 App Group 的 `SharedImports/`，主 App 从这里取。
 *
 * 两条入口：
 * 1. 扩展用 `exifbox://import?files=...` 拉起主 App（[handleIncomingUrl]）；
 * 2. 拉起失败、或用户事后手动打开 App 时，主 App 启动/回前台扫描队列补收（[scanPendingImports]）。
 *
 * 目录里的文件不能立刻删（编辑器还要读它做另存），所以用 NSUserDefaults 记录「已接收」名单。
 * 名单只用于去重（有长度上限），**不再决定文件生死**：早期实现是「先标记已接收、超过上限就删最旧文件」，
 * 批量分享超过上限时最早那批文件会在交付前就被删掉，event 里因此缺图。现在文件由
 * [pruneDeliveredFiles] 按「已交付 + 足够旧」单独清理。
 */
object IosSharedImportBridge {

    private const val APP_GROUP_ID = "group.com.fmyron.exifbox"
    private const val SHARED_IMPORTS_DIR = "SharedImports"
    private const val HANDLED_FILES_KEY = "shared_import_handled_files"

    /** 去重名单上限：只影响「同一个文件不重复投递」，与文件生命周期无关。 */
    private const val MAX_DEDUPE_FILES = 100

    /** 已交付副本的保留时长（7 天）：给编辑器留足读取/另存时间。 */
    private const val DELIVERED_FILE_TTL_SECONDS = 7.0 * 24 * 60 * 60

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
        // 先交付、后标记：标记会写去重名单，万一之后还要清理，也不能让「记录」先于「交付」
        emitEvent(newNames)
        rememberHandled(newNames)
    }

    /**
     * 启动 / 回到前台时调用：把队列里尚未接收的文件补进来。
     * 分享扩展的 `openURL` 不受 Apple 支持，失败时也不会通知主 App，这里是唯一的兜底路径。
     */
    fun scanPendingImports() {
        // 进前台时顺带清理「已交付且过期」的副本（见 pruneDeliveredFiles），
        // 放到交付逻辑之外，避免一次大批量分享被自己的淘汰策略删掉。
        pruneDeliveredFiles()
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
        // 同样先交付再标记，避免「记录先落地、交付后失败」导致这批文件永远不会再被投递
        emitEvent(pending)
        rememberHandled(pending)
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
        // 只维护去重名单，绝不在淘汰时删文件：淘汰不等于「可以丢」，工作台可能还在读旧副本
        val merged = (handledFileNames() + fileNames).distinct()
        NSUserDefaults.standardUserDefaults.setObject(merged.takeLast(MAX_DEDUPE_FILES), forKey = HANDLED_FILES_KEY)
    }

    /**
     * 清理已交付且足够旧的副本：只按「在已接收名单里 + 修改时间超过 TTL」判断，
     * 未交付的文件（不在名单里）永远不动。名单上限与文件生命周期彻底解耦。
     */
    private fun pruneDeliveredFiles() {
        val importsDir = importsDirectory() ?: return
        val handled = handledFileNames()
        if (handled.isEmpty()) return
        val now = NSDate().timeIntervalSince1970
        handled.forEach { fileName ->
            val path = importsDir.URLByAppendingPathComponent(fileName)?.path ?: return@forEach
            val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)
                ?: return@forEach
            val modified = attributes[NSFileModificationDate] as? NSDate ?: return@forEach
            if (now - modified.timeIntervalSince1970 > DELIVERED_FILE_TTL_SECONDS) {
                try {
                    NSFileManager.defaultManager.removeItemAtPath(path, null)
                } catch (_: Throwable) {
                    // 删不掉就留着，下次进前台再试；宁可不删，也不能误删还要用的副本
                }
            }
        }
    }

    private fun guessMimeFromFileName(fileName: String): String =
        ImageFormatCatalog.mimeFromExtension(fileName) ?: "image/jpeg"
}
