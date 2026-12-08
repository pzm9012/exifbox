package com.fmyron.exifbox.app

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.SaveErrorCodes
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 写入/重读两步是「已写入照片必须进历史」的关键，保存与克隆共用；
 * 这里直接覆盖取消、未预期异常、重读失败三种收尾分支。
 */
class BatchWriteTest {

    /** commonTest 没有 runBlocking：用 Unconfined 协程同步跑完挂起调用。 */
    private fun <T> runInTest(block: suspend () -> T): T {
        var result: Result<T>? = null
        CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).launch {
            result = runCatching { block() }
        }
        return result!!.getOrThrow()
    }

    private fun writeBatch(
        writes: List<Pair<PhotoAssetRef, MetadataPatch>>,
        mode: SaveMode,
        shouldPause: () -> Boolean = { false },
        onItemFinished: (Int, Int) -> Unit = { _, _ -> },
        apply: suspend (PhotoAssetRef, MetadataPatch, SaveMode) -> SaveResult,
    ): BatchWriteOutcome =
        runInTest {
            runWriteBatch(
                writes = writes,
                mode = mode,
                fallbackErrorMessage = "写入失败",
                shouldPause = shouldPause,
                onItemFinished = onItemFinished,
                apply = apply,
            )
        }

    private fun refresh(
        bundles: List<PhotoMetadataBundle>,
        shouldRefresh: (PhotoMetadataBundle) -> Boolean = { true },
        read: suspend (PhotoAssetRef) -> PhotoMetadataBundle,
    ): RefreshOutcome = runInTest { refreshBundles(bundles, shouldRefresh, read) }

    private fun asset(id: String) = PhotoAssetRef(
        id = id,
        uriOrPath = "content://media/external/images/media/$id",
        fileName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        canModifyOriginal = true,
    )

    private fun bundle(id: String) = PhotoMetadataBundle(
        asset = asset(id),
        structured = StructuredMetadata(dateTimeOriginal = "2026:05:01 12:00:00"),
        rawTags = emptyList(),
    )

    @Test
    fun runWriteBatchStopsAtCancellationAndKeepsPriorResults() {
        val writes = listOf(asset("1") to MetadataPatch(), asset("2") to MetadataPatch(), asset("3") to MetadataPatch())
        var calls = 0
        val (attempts, cancelled) = writeBatch(writes, SaveMode.MODIFY_ORIGINAL) { a, _, mode ->
            assertEquals(SaveMode.MODIFY_ORIGINAL, mode)
            calls += 1
            if (a.id == "2") throw CancellationException("cancelled")
            SaveResult(assetId = a.id, success = true)
        }

        // 第 2 张尝试时抛取消：调用发生 2 次，但只有第 1 张留下结果，第 3 张不再尝试
        assertEquals(2, calls)
        assertEquals(1, attempts.size)
        assertEquals("1", attempts.single().asset.id)
        assertTrue(attempts.single().result!!.success)
        assertEquals("cancelled", cancelled?.message)
    }

    @Test
    fun runWriteBatchTurnsUnexpectedExceptionIntoFailureAndContinues() {
        val writes = listOf(asset("1") to MetadataPatch(), asset("2") to MetadataPatch())
        val (attempts, cancelled) = writeBatch(writes, SaveMode.SAVE_AS_NEW) { a, _, _ ->
            if (a.id == "1") error("disk full")
            SaveResult(assetId = a.id, success = true)
        }

        assertNull(cancelled)
        assertEquals(2, attempts.size)
        val first = attempts.first().result!!
        assertFalse(first.success)
        assertEquals(SaveErrorCodes.UNEXPECTED_WRITE_ERROR, first.errorCode)
        assertEquals("disk full", first.errorMessage)
        // 未预期异常不能中断后续照片
        assertTrue(attempts[1].result!!.success)
    }

    @Test
    fun refreshBundlesKeepsOldValueAndCountsFailures() {
        val first = bundle("1")
        val second = bundle("2")
        fun fresh(b: PhotoMetadataBundle) =
            b.copy(structured = b.structured.copy(dateTimeOriginal = "2026:06:01 00:00:00"))

        val outcome = refresh(listOf(first, second)) { asset ->
            if (asset.id == "1") error("read boom")
            fresh(second)
        }

        assertNull(outcome.cancelled)
        assertEquals(1, outcome.failureCount)
        // 失败项保留旧 bundle（页面不得显示半新半旧的状态）
        assertEquals(first, outcome.bundles[0])
        assertEquals("2026:06:01 00:00:00", outcome.bundles[1].structured.dateTimeOriginal)
    }

    @Test
    fun refreshBundlesRecordsCancellationOnceAndSkipsUnselected() {
        val first = bundle("1")
        val second = bundle("2")
        val third = bundle("3")
        val readIds = mutableListOf<String>()

        val outcome = refresh(
            bundles = listOf(first, second, third),
            shouldRefresh = { it.asset.id != "3" },
        ) { asset ->
            readIds += asset.id
            if (asset.id == "1") throw CancellationException("refresh cancelled")
            bundle(asset.id)
        }

        assertEquals(listOf("1", "2"), readIds)
        assertEquals("refresh cancelled", outcome.cancelled?.message)
        assertEquals(0, outcome.failureCount)
        assertEquals(third, outcome.bundles[2])
    }

    @Test
    fun runWriteBatchPausesSafelyForBackgroundAndReportsProgress() {
        val writes = listOf(asset("1") to MetadataPatch(), asset("2") to MetadataPatch(), asset("3") to MetadataPatch())
        var expiring = false
        val progressUpdates = mutableListOf<Pair<Int, Int>>()

        val outcome = writeBatch(
            writes = writes,
            mode = SaveMode.MODIFY_ORIGINAL,
            shouldPause = { expiring },
            onItemFinished = { done, total -> progressUpdates += done to total },
        ) { a, _, _ ->
            if (a.id == "1") expiring = true
            SaveResult(assetId = a.id, success = true)
        }

        assertNull(outcome.cancelled)
        assertTrue(outcome.pausedForBackground)
        assertEquals(listOf("1"), outcome.attempts.map { it.asset.id })
        assertEquals(listOf(1 to 3), progressUpdates)
    }
}
