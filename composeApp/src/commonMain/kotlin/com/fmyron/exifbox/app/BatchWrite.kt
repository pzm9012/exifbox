package com.fmyron.exifbox.app

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.SaveErrorCodes
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 逐张写入的一条尝试；`result == null` 表示取消后未处理。 */
internal data class WriteAttempt(
    val asset: PhotoAssetRef,
    val patch: MetadataPatch,
    val result: SaveResult?,
)

/** 逐张写入批次的汇总结果；支持按 `(attempts, cancelled, pausedForBackground)` 解构。 */
internal data class BatchWriteOutcome(
    val attempts: List<WriteAttempt>,
    val cancelled: CancellationException?,
    val pausedForBackground: Boolean = false,
)

/**
 * 逐张写入（保存与克隆共用）：
 * 取消先记账、后台时间将尽时安全暂停、未预期异常落成失败结果，已写入的照片因此一定能进入历史。
 *
 * 单张写入放在 [NonCancellable] 里：平台写入一旦提交（`ExifInterface.saveAttributes`、
 * `PHPhotoLibrary.performChanges`），取消再让 `apply` 抛出就会丢掉「已经写成功」的结果——
 * 原图被改却不进历史、另存还会多出一张重复照片。取消只在两张之间生效。
 */
internal suspend fun runWriteBatch(
    writes: List<Pair<PhotoAssetRef, MetadataPatch>>,
    mode: SaveMode,
    fallbackErrorMessage: String,
    shouldPause: () -> Boolean = { false },
    onItemFinished: (completed: Int, total: Int) -> Unit = { _, _ -> },
    apply: suspend (PhotoAssetRef, MetadataPatch, SaveMode) -> SaveResult,
): BatchWriteOutcome {
    val attempts = mutableListOf<WriteAttempt>()
    var cancelled: CancellationException? = null
    var pausedForBackground = false
    val total = writes.size
    for ((asset, patch) in writes) {
        if (cancelled != null) break
        if (shouldPause()) {
            pausedForBackground = true
            break
        }
        // 上一张写完后调用方可能已被取消：这一张还没开始，按「未处理」停在这里
        try {
            currentCoroutineContext().ensureActive()
        } catch (ce: CancellationException) {
            cancelled = ce
            break
        }
        val result = try {
            withContext(NonCancellable) { apply(asset, patch, mode) }
        } catch (t: Throwable) {
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.UNEXPECTED_WRITE_ERROR,
                errorMessage = t.message?.takeIf { it.isNotBlank() } ?: fallbackErrorMessage,
            )
        }
        attempts += WriteAttempt(asset, patch, result)
        onItemFinished(attempts.size, total)
    }
    // 最后一张写完才发生的取消也要记账：否则调用方会把「scope 已销毁」当成正常完成
    if (cancelled == null) {
        try {
            currentCoroutineContext().ensureActive()
        } catch (ce: CancellationException) {
            cancelled = ce
        }
    }
    return BatchWriteOutcome(
        attempts = attempts,
        cancelled = cancelled,
        pausedForBackground = pausedForBackground,
    )
}

/** 收尾重读的结果：失败保留旧值并计数（调用方转成警告），取消先记账、状态提交后再透传。 */
internal data class RefreshOutcome(
    val bundles: List<PhotoMetadataBundle>,
    val cancelled: CancellationException?,
    val failureCount: Int,
)

/**
 * 收尾阶段按需重读选区照片（保存 / 克隆 / 撤销共用）。
 * [shouldRefresh] 为 false 的照片原样保留，避免多余的磁盘 / iCloud I/O。
 *
 * 一次取消后立刻停止继续重读：后续每张都会立刻再抛一次取消，纯属浪费。
 */
internal suspend fun refreshBundles(
    bundles: List<PhotoMetadataBundle>,
    shouldRefresh: (PhotoMetadataBundle) -> Boolean = { true },
    read: suspend (PhotoAssetRef) -> PhotoMetadataBundle,
): RefreshOutcome {
    var cancelled: CancellationException? = null
    var failureCount = 0
    val refreshed = mutableListOf<PhotoMetadataBundle>()
    for (bundle in bundles) {
        if (cancelled != null) {
            refreshed += bundle
            continue
        }
        if (!shouldRefresh(bundle)) {
            refreshed += bundle
            continue
        }
        val readBundle = try {
            read(bundle.asset)
        } catch (ce: CancellationException) {
            cancelled = ce
            bundle
        } catch (_: Throwable) {
            failureCount += 1
            bundle
        }
        refreshed += readBundle
    }
    return RefreshOutcome(refreshed, cancelled, failureCount)
}
