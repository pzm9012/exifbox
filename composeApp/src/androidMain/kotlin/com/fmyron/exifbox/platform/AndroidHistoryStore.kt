package com.fmyron.exifbox.platform

import android.content.Context
import com.fmyron.exifbox.domain.HistoryCodec
import com.fmyron.exifbox.domain.HistoryLoadResult
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 端撤销历史持久化：以原子写-重命名的方式落盘到应用私有目录 `files/history/edit_batches.json`。
 * 进程被杀或断电时不会破坏原文件。
 *
 * 读不出来时**不能**当成空历史：这里把损坏文件改名为 `edit_batches.json.corrupt-<时间戳>` 留存，
 * 再由控制器提示用户；改名都失败时返回 `Corrupted(null)`，控制器会禁止本次会话覆盖落盘。
 * 该目录不进系统备份（见 `androidApp/src/main/res/xml/backup_rules.xml` 与 `data_extraction_rules.xml`）：
 * 快照含 GPS、机身序列号、作者等敏感信息，不该随 Auto Backup 上云。
 */
class AndroidHistoryStore(
    context: Context,
    private val file: File = File(File(context.applicationContext.filesDir, "history"), "edit_batches.json"),
) : HistoryStore {

    private val mutex = Mutex()

    override suspend fun load(): HistoryLoadResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) return@withLock HistoryLoadResult.Missing
            val raw = try {
                file.readText(Charsets.UTF_8)
            } catch (_: java.io.IOException) {
                return@withLock HistoryLoadResult.Unreadable
            }
            val decoded = HistoryCodec.decode(raw)
                ?: return@withLock HistoryLoadResult.Corrupted(quarantineCorruptFile())
            HistoryLoadResult.Loaded(decoded)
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

    /** 把读不出来的历史文件改名留存；返回新路径，失败返回 null。 */
    private fun quarantineCorruptFile(): String? {
        val stamp = System.currentTimeMillis()
        val backup = File(file.parentFile, "${file.name}.corrupt-$stamp")
        return runCatching {
            if (file.renameTo(backup)) backup.absolutePath else null
        }.getOrNull()
    }
}
