package com.fmyron.exifbox.app

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.BatchTimeMode
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExifEditorControllerTest {

    private class FakeExifRepository : PlatformExifRepository {
        override val supportsInPlaceExifEdit: Boolean = true

        var readCalls: Int = 0
        var writePermissionCalls: Int = 0
        var applyPatchCalls: Int = 0
        var restoreCalls: Int = 0

        var pendingReadGate: CompletableDeferred<Unit>? = null
        var nextReadAction: ((PhotoAssetRef) -> Unit)? = null
        var pendingApplyGate: CompletableDeferred<Unit>? = null
        var grantWritePermission: Boolean = true
        var nextApplyResult: ((PhotoAssetRef, MetadataPatch, SaveMode) -> SaveResult)? = null
        val lastAppliedModes = mutableListOf<SaveMode>()

        override suspend fun readMetadata(
            asset: PhotoAssetRef,
            onCloudDownloadProgress: ((Float) -> Unit)?,
        ): PhotoMetadataBundle {
            readCalls += 1
            nextReadAction?.invoke(asset)
            pendingReadGate?.await()
            return PhotoMetadataBundle(
                asset = asset,
                structured = StructuredMetadata(dateTimeOriginal = "2026:01:01 12:00:00"),
                rawTags = emptyList(),
            )
        }

        override suspend fun requestWritePermission(assets: List<PhotoAssetRef>): Boolean {
            writePermissionCalls += 1
            return grantWritePermission
        }

        override suspend fun applyMetadataPatch(
            asset: PhotoAssetRef,
            patch: MetadataPatch,
            mode: SaveMode,
        ): SaveResult {
            applyPatchCalls += 1
            lastAppliedModes += mode
            pendingApplyGate?.await()
            return nextApplyResult?.invoke(asset, patch, mode)
                ?: SaveResult(assetId = asset.id, success = true)
        }

        override suspend fun restoreSnapshot(
            asset: PhotoAssetRef,
            beforeBundle: PhotoMetadataBundle,
        ): SaveResult {
            restoreCalls += 1
            return SaveResult(assetId = asset.id, success = true)
        }
    }

    private fun asset(id: String) = PhotoAssetRef(
        id = id,
        uriOrPath = "content://media/external/images/media/$id",
        fileName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        canModifyOriginal = true,
    )

    private fun newController(repo: FakeExifRepository): ExifEditorController {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        return ExifEditorController(repository = repo, scope = scope)
    }

    @Test
    fun ignoresRepeatedPhotoPickerWhileLoading() {
        val repo = FakeExifRepository()
        val readGate = CompletableDeferred<Unit>()
        repo.pendingReadGate = readGate
        val controller = newController(repo)

        var pickerCalls = 0
        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> {
                pickerCalls += 1
                return listOf(asset("1"))
            }
        }

        var loadedCount = 0
        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = { loadedCount += 1 },
        )
        assertTrue(controller.state.isProcessing)
        assertEquals(1, pickerCalls)
        assertEquals(1, repo.readCalls)

        // 加载未完成期间再次触发选图，应直接被守卫忽略
        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = { loadedCount += 1 },
        )
        assertEquals(1, pickerCalls)
        assertEquals(1, repo.readCalls)

        readGate.complete(Unit)
        assertFalse(controller.state.isProcessing)
        assertEquals(1, loadedCount)
        assertEquals(listOf("1"), controller.state.selectedBundles.map { it.asset.id })
    }

    @Test
    fun ignoresRepeatedConfirmSaveWhileProcessing() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applySingleTime("2026:05:01 10:00:00")

        val saveGate = CompletableDeferred<Unit>()
        repo.pendingApplyGate = saveGate

        controller.confirmSave(SaveMode.SAVE_AS_NEW)
        assertTrue(controller.state.isProcessing)
        assertEquals(1, repo.applyPatchCalls)

        // 保存未完成期间重复确认，不应发起第二次写入
        controller.confirmSave(SaveMode.SAVE_AS_NEW)
        assertEquals(1, repo.applyPatchCalls)

        saveGate.complete(Unit)
        assertFalse(controller.state.isProcessing)
        assertFalse(controller.state.hasPendingChanges)
    }

    @Test
    fun skipsAlreadyRevertedBatchOnRestore() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        val bundle = PhotoMetadataBundle(
            asset = asset("1"),
            structured = StructuredMetadata(dateTimeOriginal = "2026:01:01 12:00:00"),
            rawTags = emptyList(),
        )
        val revertedBatch = HistoryBatchSummary(
            batchId = "batch_1",
            title = "IMG_1.jpg",
            timestampLabel = "刚刚",
            photoCount = 1,
            reverted = true,
            snapshots = listOf(bundle),
        )

        controller.restoreBatch(revertedBatch)
        assertEquals(0, repo.writePermissionCalls)
        assertEquals(0, repo.restoreCalls)
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun queuesSharedImportDuringProcessingAndDrainsAfterCompletion() {
        val repo = FakeExifRepository()
        val readGate = CompletableDeferred<Unit>()
        repo.pendingReadGate = readGate
        val controller = newController(repo)

        var firstLoaded = 0
        controller.loadAssets(listOf(asset("1")), onLoaded = { firstLoaded += 1 })
        assertTrue(controller.state.isProcessing)

        var resetCalls = 0
        var sharedLoaded = 0
        // 处理中收到外部/分享导入：先排队暂存，不丢失也不并发打断当前读图
        controller.handleSharedImport(
            assets = listOf(asset("2")),
            onResetToRoot = { resetCalls += 1 },
            onLoaded = { sharedLoaded += 1 },
        )
        assertEquals(0, resetCalls)
        assertEquals(0, sharedLoaded)

        // 放行第一批读图后，排队中的分享导入应立即自动消费并替换选区
        repo.pendingReadGate = null
        readGate.complete(Unit)

        assertFalse(controller.state.isProcessing)
        assertEquals(1, firstLoaded)
        assertEquals(1, resetCalls)
        assertEquals(1, sharedLoaded)
        assertEquals(listOf("2"), controller.state.selectedBundles.map { it.asset.id })
    }

    @Test
    fun rememberedSaveModeSkipsSheetAndEmitsToast() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
            initialSaveModePreference = SaveModePreference.MODIFY_ORIGINAL,
            onShowToast = { toasts += it },
        )

        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> = listOf(asset("1"))
        }
        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = {},
        )
        controller.applyArtist("Alice")
        controller.openSaveSheet()

        assertFalse(controller.state.showSaveSheet)
        assertEquals(listOf(SaveMode.MODIFY_ORIGINAL), repo.lastAppliedModes)
        assertEquals(listOf("保存成功"), toasts)

        // 切回每次询问后应重新弹窗
        controller.updateSaveModePreference(SaveModePreference.ASK_EVERY_TIME)
        controller.applyArtist("Bob")
        controller.openSaveSheet()
        assertTrue(controller.state.showSaveSheet)
    }

    @Test
    fun toastReportsBatchFailurePermissionDeniedAndSafRenameUriRefresh() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
            onShowToast = { toasts += it },
        )

        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> = listOf(asset("1"), asset("2"))
        }
        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = {},
        )

        // 1. 取消授权时提示失败原因
        repo.grantWritePermission = false
        controller.applyArtist("A")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertEquals("保存失败，未获得原图修改授权", toasts.last())

        // 2. 写入失败时提示具体原因
        repo.grantWritePermission = true
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(assetId = a.id, success = false, errorMessage = "磁盘空间不足")
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertEquals("保存失败，磁盘空间不足", toasts.last())

        // 3. 批量保存成功 + SAF 重命名 URI 刷新
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(
                assetId = a.id,
                success = true,
                newAssetId = "content://com.android.externalstorage.documents/document/renamed_${a.id}.jpg",
            )
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertEquals("保存成功 2 张", toasts.last())
        assertEquals(
            "content://com.android.externalstorage.documents/document/renamed_1.jpg",
            controller.state.selectedBundles.first().asset.uriOrPath,
        )
    }

    @Test
    fun surfacesRenameWarningInsteadOfSilentSuccess() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
            onShowToast = { toasts += it },
        )

        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> = listOf(asset("1"))
        }
        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = {},
        )

        // 元数据写入成功但重命名失败：必须提示原因，不能报「保存成功」
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(
                assetId = a.id,
                success = true,
                warningMessage = "重命名为 IMG_20260101_120000.jpg 失败（媒体库未接受改名）",
            )
        }
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        assertEquals("重命名为 IMG_20260101_120000.jpg 失败（媒体库未接受改名）", toasts.last())
        assertTrue(controller.state.statusMessage.orEmpty().contains("重命名"))
    }

    @Test
    fun editsAreBlockedWhileSaveIsProcessing() {
        val repo = FakeExifRepository()
        val applyGate = CompletableDeferred<Unit>()
        repo.pendingApplyGate = applyGate
        val controller = newController(repo)

        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("OriginalEdit")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertTrue(controller.state.isProcessing)

        // 保存进行中的编辑必须被拦截，避免被保存结束时清空
        controller.applyArtist("LostEdit")
        controller.applyLocation(39.9, 116.4)
        assertEquals("OriginalEdit", controller.state.pendingPatch.newArtist)
        assertEquals(null, controller.state.pendingPatch.newLatitudeWgs84)

        applyGate.complete(Unit)
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun loadAssetsPropagatesCancellationExceptionWithoutSwallowing() {
        val repo = FakeExifRepository()
        repo.nextReadAction = { a ->
            if (a.id == "1") throw CancellationException("cancelled")
        }
        val controller = newController(repo)
        var loadedCalled = false

        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = { loadedCalled = true })
        // 取消后不应继续读取第 2 张，也不应触发 onLoaded 导航副作用
        assertEquals(1, repo.readCalls)
        assertFalse(loadedCalled)
    }

    @Test
    fun partialFailureFreezesRetryTargetsAndAppendClearsThemToAvoidCollision() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1"), asset("2"), asset("3")), onLoaded = {})

        controller.applyBatchTimePlan(
            BatchTimePlan(
                mode = BatchTimeMode.SEQUENTIAL,
                baseDateTime = "2026:01:01 12:00:00",
                stepSeconds = 10,
            ),
        )
        // 第 1 张成功，第 2、3 张失败
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(assetId = a.id, success = a.id == "1", errorMessage = if (a.id == "1") null else "IO error")
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        assertEquals(listOf("2", "3"), controller.state.selectedBundles.map { it.asset.id })
        assertEquals("2026:01:01 12:00:10", controller.state.batchTimeRetryTargets["2"])
        assertEquals("2026:01:01 12:00:20", controller.state.batchTimeRetryTargets["3"])
        assertFalse(controller.state.canUndo)

        // 追加新照片 4 时，应清空冻结表与顺序计划防止撞时间
        controller.loadAssets(listOf(asset("4")), append = true, onLoaded = {})
        assertEquals(listOf("2", "3", "4"), controller.state.selectedBundles.map { it.asset.id })
        assertTrue(controller.state.batchTimeRetryTargets.isEmpty())
        assertEquals(null, controller.state.batchTimePlan)
    }
}
