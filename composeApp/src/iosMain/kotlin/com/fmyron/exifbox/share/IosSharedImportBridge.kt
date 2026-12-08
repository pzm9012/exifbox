@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.share

import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import com.fmyron.exifbox.domain.usecase.SharedImportPathGuard
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSMutableArray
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
 * 名单不再按固定条数截断（截断会让 7 天内超过上限的老副本被挤出名单、下次前台扫描复活重投），
 * 而是由 [pruneDeliveredFiles] 在文件已不存在或超过 TTL 且成功删除后同步从名单移除，
 * 使名单规模天然与目录里仍在有效期内的副本数一致。
 */
object IosSharedImportBridge {

    private const val APP_GROUP_ID = "group.com.fmyron.exifbox"
    private const val SHARED_IMPORTS_DIR = "SharedImports"
    private const val HANDLED_FILES_KEY = "shared_import_handled_files"

    /** 已交付副本的保留时长（7 天）：给编辑器留足读取/另存时间。 */
    private const val DELIVERED_FILE_TTL_SECONDS = 7.0 * 24 * 60 * 60

    private var eventCounter = 0L
    /**
     * 已放进 Channel、但 App 还没确认消费的文件名。只存在于内存：
     * 进程若在消费前结束，这份名单随进程消失，下次启动会重新投递（文件仍在磁盘）。
     * 同一时刻最多只有一个批次在飞，避免 `collectAsState` 把连续事件合并丢失。
     */
    private val inFlightFileNames = mutableListOf<String>()

    /** 本进程确认过消费的文件；TTL 清理不能删它们（编辑器可能还要读/另存）。 */
    private val acknowledgedFileNames = mutableSetOf<String>()
    // 用 Channel 而不是 StateFlow：冷启动时「URL 直达 B」与「前台补收 A」可能先后发事件，
    // StateFlow 只保留最新值、旧事件会连同「已投递」标记一起丢失；Channel 会在收集器挂载前缓存。
    private val sharedImportChannel = Channel<SharedImportEvent>(Channel.UNLIMITED)
    val sharedImportEvents: Flow<SharedImportEvent> = sharedImportChannel.receiveAsFlow()

    fun handleIncomingUrl(urlString: String) {
        val components = NSURLComponents.componentsWithString(urlString) ?: return
        if (components.scheme != "exifbox" || components.host != "import") return

        val filesParam = components.queryItems
            ?.filterIsInstance<NSURLQueryItem>()
            ?.firstOrNull { it.name == "files" }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: return

        val fileNames = filesParam.split(',')
            .map { it.trim() }
            .filter { SharedImportPathGuard.isSafeFileName(it) }
            .distinct()
        if (fileNames.isEmpty()) return
        // 启动扫描与 URL 回调可能先后都命中同一批文件；已确认消费过的不再重复投递
        val excluded = handledFileNames().toSet() + inFlightFileNames
        val newNames = fileNames.filter { it !in excluded }
        if (newNames.isEmpty()) return
        // 入队不等于消费：这里只投递，等 App 真正加载完再 acknowledgeHandled 落名单，
        // 否则「入队后进程被杀」会让文件被永久标记却从未加载（7 天后被 TTL 清理）
        emitEvent(newNames)
    }

    /**
     * 启动 / 回到前台时调用：把队列里尚未接收的文件补进来。
     * 分享扩展的 `openURL` 不受 Apple 支持，失败时也不会通知主 App，这里是唯一的兜底路径。
     */
    fun scanPendingImports() {
        // 进前台时顺带清理「已交付且过期」的副本（见 pruneDeliveredFiles），
        // 放到交付逻辑之外，避免一次大批量分享被自己的淘汰策略删掉。
        pruneDeliveredFiles()
        deliverPendingImports()
    }

    /** 只投递待收文件，不做 TTL 清理（ACK 后的补投走这里）。 */
    private fun deliverPendingImports() {
        val importsDir = importsDirectory() ?: return
        val dirPath = importsDir.path ?: return
        val allFiles = NSFileManager.defaultManager.subpathsAtPath(dirPath)
            ?.filterIsInstance<String>()
            ?.filter { it.isNotBlank() && !it.contains('/') }
            ?: return
        if (allFiles.isEmpty()) return

        val excluded = handledFileNames().toSet() + inFlightFileNames
        val pending = allFiles.filter { it !in excluded }
        if (pending.isEmpty()) return
        // 只有 emitEvent 真正投递成功才进入 in-flight；handled 等消费完成后再确认
        emitEvent(pending)
    }

    private fun emitEvent(fileNames: List<String>): List<String> {
        // 同一时刻只允许一个批次在飞：Channel 本身不丢事件，但 Compose 侧用 collectAsState 承接，
        // 连续两个事件会被合并成最后一个，第二个批次就等于没交付。
        if (inFlightFileNames.isNotEmpty()) return emptyList()
        val importsDir = importsDirectory() ?: return emptyList()
        val deliveredNames = mutableListOf<String>()
        val assets = fileNames.mapNotNull { fileName ->
            val path = resolveSafeImportPath(importsDir, fileName) ?: return@mapNotNull null
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return@mapNotNull null
            deliveredNames += fileName
            PhotoAssetRef(
                id = path,
                uriOrPath = path,
                fileName = fileName.substringAfter('_', fileName),
                mimeType = guessMimeFromFileName(fileName),
                canModifyOriginal = false,
            )
        }
        if (assets.isEmpty()) return emptyList()
        eventCounter += 1L
        val sent = sharedImportChannel.trySend(SharedImportEvent(eventId = eventCounter, assets = assets))
        if (sent.isFailure) {
            // 收集端已关闭：不登记 in-flight，下次扫描还能重新投递
            return emptyList()
        }
        inFlightFileNames += deliveredNames
        return deliveredNames
    }

    /**
     * App 确认已消费这些副本（加载完成或读取失败），把它们写入持久化名单并从 in-flight 移除；
     * 若队列里还有待收文件，立即投递下一批。
     *
     * 这是「成功消费后才 ACK」的唯一入口：未经确认的文件不会被 pruneDeliveredFiles 删除，
     * 进程中途退出后下次启动会重新投递。
     */
    fun acknowledgeHandled(paths: List<String>) {
        if (paths.isEmpty()) return
        val names = paths.mapNotNull { path ->
            val name = path.substringAfterLast('/')
            name.takeIf { SharedImportPathGuard.isSafeFileName(it) }
        }
        if (names.isEmpty()) return
        inFlightFileNames.removeAll(names.toSet())
        rememberHandled(names)
        // 本进程确认过的副本仍在被编辑器使用（另存/回读），TTL 清理必须放过它们
        acknowledgedFileNames += names
        // 只补投下一批，不做 prune：刚确认的文件可能已经超过 TTL，删了会打断正在进行的编辑
        deliverPendingImports()
    }

    /** 校验文件名仅含单段 basename，并确认标准化后的真实路径严格位于 SharedImports 目录内。 */
    private fun resolveSafeImportPath(importsDir: NSURL, fileName: String): String? {
        if (!SharedImportPathGuard.isSafeFileName(fileName)) return null
        val basePath = (importsDir.standardizedURL ?: importsDir).path ?: return null
        val fileUrl = importsDir.URLByAppendingPathComponent(fileName, isDirectory = false) ?: return null
        val resolvedPath = (fileUrl.standardizedURL ?: fileUrl).path ?: return null
        if (!SharedImportPathGuard.isPathInsideDirectory(basePath, resolvedPath)) return null
        return resolvedPath
    }

    private fun importsDirectory(): NSURL? {
        val containerUrl = NSFileManager.defaultManager
            .containerURLForSecurityApplicationGroupIdentifier(APP_GROUP_ID)
            ?: return null
        return containerUrl.URLByAppendingPathComponent(SHARED_IMPORTS_DIR, isDirectory = true)
    }

    /**
     * NSUserDefaults 只接受 property-list 对象：Kotlin `List` 不能直接塞进 `setObject(id)`，
     * 必须先转成 NSArray（否则运行时是未知对象，名单要么崩溃要么读不回，去重直接失效）。
     */
    private fun writeHandledFileNames(names: List<String>) {
        val array = NSMutableArray()
        names.forEach { array.addObject(it) }
        NSUserDefaults.standardUserDefaults.setObject(array, forKey = HANDLED_FILES_KEY)
    }

    private fun handledFileNames(): List<String> =
        NSUserDefaults.standardUserDefaults.stringArrayForKey(HANDLED_FILES_KEY)
            ?.filterIsInstance<String>()
            ?: emptyList()

    private fun rememberHandled(fileNames: List<String>) {
        // 不按固定条数截断：仍在目录里且未过 TTL 的副本必须留在名单里，
        // 否则被挤出名单后下次 scanPendingImports 会把老照片重新投递一遍。
        val merged = (handledFileNames() + fileNames).distinct()
        writeHandledFileNames(merged)
    }

    /**
     * 清理已交付且足够旧的副本，并同步压缩去重名单：
     * - 未交付的文件（不在名单里）永远不动；
     * - 磁盘上已不存在或已过期并成功删除的条目从名单移除；
     * - 删除失败的条目保留在名单里，防止下次前台扫描重复投递。
     */
    private fun pruneDeliveredFiles() {
        val importsDir = importsDirectory() ?: return
        val handled = handledFileNames()
        if (handled.isEmpty()) return
        val fileManager = NSFileManager.defaultManager
        val now = NSDate().timeIntervalSince1970
        val remaining = mutableListOf<String>()
        handled.forEach { fileName ->
            val path = resolveSafeImportPath(importsDir, fileName)
            if (path == null || !fileManager.fileExistsAtPath(path)) {
                return@forEach
            }
            if (fileName in acknowledgedFileNames) {
                // 本进程还在用这份副本：保留到下次冷启动再按 TTL 清理
                remaining += fileName
                return@forEach
            }
            val attributes = fileManager.attributesOfItemAtPath(path, error = null)
            val modified = attributes?.get(NSFileModificationDate) as? NSDate
            if (modified != null && now - modified.timeIntervalSince1970 > DELIVERED_FILE_TTL_SECONDS) {
                val removed = try {
                    fileManager.removeItemAtPath(path, null)
                } catch (_: Throwable) {
                    false
                }
                if (removed || !fileManager.fileExistsAtPath(path)) {
                    return@forEach
                }
            }
            remaining += fileName
        }
        if (remaining.size != handled.size) {
            writeHandledFileNames(remaining)
        }
    }

    private fun guessMimeFromFileName(fileName: String): String =
        ImageFormatCatalog.mimeFromExtension(fileName) ?: "image/jpeg"
}
