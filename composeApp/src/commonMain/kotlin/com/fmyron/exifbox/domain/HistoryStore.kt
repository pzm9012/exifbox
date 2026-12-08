package com.fmyron.exifbox.domain

import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 撤销修改历史持久化契约。
 *
 * 写入原图前生成的元数据快照经此接口落盘（Android 私有目录原子 JSON、iOS Application Support 原子 JSON），
 * 杀进程重启后历史页仍可读取并撤销。
 */
interface HistoryStore {
    suspend fun loadBatches(): List<HistoryBatchSummary>
    suspend fun saveBatches(batches: List<HistoryBatchSummary>)
}

/**
 * 历史保留策略（见 PROJECT §2.5）：最多保留 100 批次且不超过 30 天。
 * [batches] 约定按最新在前排列。
 */
object HistoryRetentionPolicy {
    const val MAX_BATCHES: Int = 100
    const val MAX_AGE_MS: Long = 30L * 24 * 60 * 60 * 1000L

    fun prune(
        batches: List<HistoryBatchSummary>,
        nowEpochMs: Long,
    ): List<HistoryBatchSummary> {
        if (batches.isEmpty()) return emptyList()
        return batches
            .filter { batch ->
                // 兼容未带时间戳的旧记录（createdAtEpochMs == 0L）：仅受条数上限约束
                batch.createdAtEpochMs <= 0L || (nowEpochMs - batch.createdAtEpochMs) <= MAX_AGE_MS
            }
            .take(MAX_BATCHES)
    }
}

/**
 * 撤销历史 JSON 编解码：允许忽略未来版本新增字段，坏文件静默回退为空列表避免阻塞启动。
 */
object HistoryCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(batches: List<HistoryBatchSummary>): String = json.encodeToString(batches)

    fun decode(raw: String): List<HistoryBatchSummary> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<HistoryBatchSummary>>(raw) }
            .getOrDefault(emptyList())
    }
}

/** 测试或无落盘需求场景使用的内存实现。 */
class InMemoryHistoryStore(
    initial: List<HistoryBatchSummary> = emptyList(),
) : HistoryStore {
    private var stored: List<HistoryBatchSummary> = initial

    override suspend fun loadBatches(): List<HistoryBatchSummary> = stored

    override suspend fun saveBatches(batches: List<HistoryBatchSummary>) {
        stored = batches
    }
}
