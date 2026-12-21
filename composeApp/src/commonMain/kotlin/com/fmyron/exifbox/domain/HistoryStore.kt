package com.fmyron.exifbox.domain

import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 读取撤销历史的结果。
 *
 * 必须把「没有记录」与「有记录但读不出来」分开：把后者当成空历史，下一次保存就会用新列表整份覆盖磁盘，
 * 用户之前所有批次的撤销记录都找不回来。
 */
sealed interface HistoryLoadResult {
    data class Loaded(val batches: List<HistoryBatchSummary>) : HistoryLoadResult

    /**
     * 文件内容无法解析。
     * [quarantinedPath] 是损坏文件被改名留存的路径；为 null 表示隔离也失败，
     * 此时本次会话禁止落盘，避免覆盖磁盘上唯一的一份记录。
     */
    data class Corrupted(val quarantinedPath: String?) : HistoryLoadResult

    data object Missing : HistoryLoadResult

    /** 无法读取文件内容，保留原文件并阻止本次会话覆盖。 */
    data object Unreadable : HistoryLoadResult
}

/**
 * 撤销修改历史持久化契约。
 *
 * 写入原图前生成的元数据快照经此接口落盘（Android 私有目录原子 JSON、iOS Application Support 原子 JSON），
 * 杀进程重启后历史页仍可读取并撤销。
 */
interface HistoryStore {
    suspend fun load(): HistoryLoadResult

    /** 全量覆盖写入；失败直接抛出，由调用方转成可见提示（不能静默吞掉）。 */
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
 * 撤销历史 JSON 编解码。`decode` 返回 null 表示「内容存在但不合法」，调用方须按损坏处理。
 */
object HistoryCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(batches: List<HistoryBatchSummary>): String = json.encodeToString(batches)

    fun decode(raw: String): List<HistoryBatchSummary>? {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<HistoryBatchSummary>>(raw) }.getOrNull()
    }
}

/** 测试或无落盘需求场景使用的内存实现。 */
class InMemoryHistoryStore(
    initial: List<HistoryBatchSummary> = emptyList(),
) : HistoryStore {
    private var stored: List<HistoryBatchSummary> = initial

    override suspend fun load(): HistoryLoadResult = HistoryLoadResult.Loaded(stored)

    override suspend fun saveBatches(batches: List<HistoryBatchSummary>) {
        stored = batches
    }
}
