@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.fmyron.exifbox.platform

import com.fmyron.exifbox.domain.HistoryCodec
import com.fmyron.exifbox.domain.HistoryLoadResult
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

/**
 * iOS 端撤销历史持久化：以 `atomically = true` 落盘到 `Application Support/ExifBox/history_batches.json`。
 *
 * - 读不出来时把坏文件改名成 `history_batches.json.corrupt-<时间戳>` 留存，返回 `Corrupted`，不当作空历史；
 * - 历史目录与文件都设置 `NSURLIsExcludedFromBackupKey`：快照含 GPS、机身序列号、作者等敏感信息，
 *   不该随 iCloud 备份上云。
 */
class IosHistoryStore : HistoryStore {

    private val mutex = Mutex()

    override suspend fun load(): HistoryLoadResult = withContext(Dispatchers.Default) {
        mutex.withLock {
            val path = historyFilePath() ?: return@withLock HistoryLoadResult.Unreadable
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
                return@withLock HistoryLoadResult.Missing
            }
            val data = NSData.dataWithContentsOfFile(path)
                ?: return@withLock HistoryLoadResult.Unreadable
            val raw = NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
                ?: return@withLock HistoryLoadResult.Corrupted(quarantineCorruptFile(path))
            val decoded = HistoryCodec.decode(raw)
                ?: return@withLock HistoryLoadResult.Corrupted(quarantineCorruptFile(path))
            HistoryLoadResult.Loaded(decoded)
        }
    }

    override suspend fun saveBatches(batches: List<HistoryBatchSummary>) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val dir = historyDirectoryPath() ?: return@withLock
            // 目录必须先建（excludeFromBackup 只建它的父目录）；写失败要抛出，让控制器提示，
            // 否则「历史没落盘」会被当成成功
            NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
            excludeFromBackup(dir)
            val path = "$dir/$HISTORY_FILE_NAME"
            // Kotlin/Native 的 String 与 NSString 是两套类型，不能 as 强转；改为 UTF-8 字节写 NSData。
            // dataWithBytes 会拷贝数据，usePinned 结束后不受影响。
            val bytes = HistoryCodec.encode(batches).encodeToByteArray()
            val data = if (bytes.isEmpty()) {
                NSData.dataWithBytes(null, 0u)
            } else {
                bytes.usePinned { pinned ->
                    NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong())
                }
            }
            val written = data.writeToFile(path, true)
            if (!written) {
                error("writeToFile failed: $path")
            }
            excludeFromBackup(path)
        }
    }

    private fun historyDirectoryPath(): String? {
        val base = NSSearchPathForDirectoriesInDomains(
            NSApplicationSupportDirectory,
            NSUserDomainMask,
            true,
        ).firstOrNull() as? String ?: return null
        return "$base/$APP_SUBDIR"
    }

    private fun historyFilePath(): String? = historyDirectoryPath()?.let { "$it/$HISTORY_FILE_NAME" }

    /** 把损坏的历史文件改名留存；返回新路径，失败返回 null（此时调用方禁止覆盖落盘）。 */
    private fun quarantineCorruptFile(path: String): String? {
        val stamp = NSDate().timeIntervalSince1970.toLong()
        val backup = "$path.corrupt-$stamp"
        val moved = NSFileManager.defaultManager.moveItemAtPath(path, backup, null)
        return if (moved) backup else null
    }

    private fun excludeFromBackup(path: String) {
        try {
            NSFileManager.defaultManager.createDirectoryAtPath(
                path.substringBeforeLast('/', path),
                true,
                null,
                null,
            )
            val url = NSURL.fileURLWithPath(path)
            url.setResourceValue(true, NSURLIsExcludedFromBackupKey, null)
        } catch (_: Throwable) {
            // 尽力而为：备份排除失败不影响历史本身的读写
        }
    }

    private companion object {
        const val APP_SUBDIR = "ExifBox"
        const val HISTORY_FILE_NAME = "history_batches.json"
    }
}
