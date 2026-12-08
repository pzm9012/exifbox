package com.fmyron.exifbox.platform

import android.content.Context
import com.fmyron.exifbox.domain.HistoryCodec
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 端撤销历史持久化：以原子写-重命名的方式落盘到应用私有目录 `files/history/edit_batches.json`。
 * 进程被杀或断电时不会破坏原文件；反序列化失败时返回空列表避免阻塞启动。
 */
class AndroidHistoryStore(
    context: Context,
    private val file: File = File(File(context.applicationContext.filesDir, "history"), "edit_batches.json"),
) : HistoryStore {

    private val mutex = Mutex()

    override suspend fun loadBatches(): List<HistoryBatchSummary> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) return@withLock emptyList()
            runCatching { HistoryCodec.decode(file.readText(Charsets.UTF_8)) }
                .getOrDefault(emptyList())
        }
    }

    override suspend fun saveBatches(batches: List<HistoryBatchSummary>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val encoded = HistoryCodec.encode(batches)
            val tempFile = File(parent, "${file.name}.tmp")
            tempFile.writeText(encoded, Charsets.UTF_8)
            if (!tempFile.renameTo(file)) {
                // 部分文件系统不支持覆盖 rename：回退为直接覆写后删临时文件
                file.writeText(encoded, Charsets.UTF_8)
                tempFile.delete()
            }
        }
    }
}
