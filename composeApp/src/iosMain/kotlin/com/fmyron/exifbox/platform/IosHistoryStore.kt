@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.platform

import com.fmyron.exifbox.domain.HistoryCodec
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

/**
 * iOS 端撤销历史持久化：以 `atomically = true` 落盘到 `Application Support/ExifBox/history_batches.json`。
 */
class IosHistoryStore : HistoryStore {

    private val mutex = Mutex()

    override suspend fun loadBatches(): List<HistoryBatchSummary> = withContext(Dispatchers.Default) {
        mutex.withLock {
            val path = historyFilePath() ?: return@withLock emptyList()
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return@withLock emptyList()
            val raw = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
                ?: return@withLock emptyList()
            HistoryCodec.decode(raw)
        }
    }

    override suspend fun saveBatches(batches: List<HistoryBatchSummary>) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val dir = historyDirectoryPath() ?: return@withLock
            NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
            val path = "$dir/$HISTORY_FILE_NAME"
            val encoded = HistoryCodec.encode(batches) as NSString
            encoded.writeToFile(path, true, NSUTF8StringEncoding, null)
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

    private companion object {
        const val APP_SUBDIR = "ExifBox"
        const val HISTORY_FILE_NAME = "history_batches.json"
    }
}
