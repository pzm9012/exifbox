package com.fmyron.exifbox.app

import com.fmyron.exifbox.domain.BackgroundTaskGuard
import com.fmyron.exifbox.domain.BackgroundTaskSession
import com.fmyron.exifbox.domain.HistoryRetentionPolicy
import com.fmyron.exifbox.domain.HistoryLoadResult
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.domain.InMemoryHistoryStore
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.NoOpBackgroundTaskGuard
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.RestoreScope
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.BatchTimeMode
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.fmyron.exifbox.i18n.AppLanguage
import com.fmyron.exifbox.i18n.AppStringsProvider
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExifEditorControllerTest {
    @BeforeTest
    fun setChineseLocaleForLegacyAssertions() {
        AppStringsProvider.languageOverride = AppLanguage.ZH
    }

    @AfterTest
    fun resetLocaleOverride() {
        AppStringsProvider.languageOverride = null
    }


    private class FakeExifRepository(
        override val supportsInPlaceExifEdit: Boolean = true,
    ) : PlatformExifRepository {

        var readCalls: Int = 0
        var writePermissionCalls: Int = 0
        var applyPatchCalls: Int = 0
        var restoreCalls: Int = 0
        var exportStaticCalls: Int = 0

        var pendingReadGate: CompletableDeferred<Unit>? = null
        var nextReadAction: ((PhotoAssetRef) -> Unit)? = null
        var pendingApplyGate: CompletableDeferred<Unit>? = null
        var pendingPermissionGate: CompletableDeferred<Unit>? = null
        var exportStaticGate: CompletableDeferred<Unit>? = null
        var permissionError: Throwable? = null
        var grantWritePermission: Boolean = true
        var nextApplyResult: ((PhotoAssetRef, MetadataPatch, SaveMode) -> SaveResult)? = null
        var nextReadBundle: ((PhotoAssetRef) -> PhotoMetadataBundle)? = null
        var nextRestoreAction: (suspend (PhotoAssetRef) -> Unit)? = null
        var nextRestoreResult: ((PhotoAssetRef) -> SaveResult)? = null
        var nextExportStaticResult: ((PhotoAssetRef) -> SaveResult)? = null
        val lastAppliedModes = mutableListOf<SaveMode>()
        val requestedPermissionModes = mutableListOf<SaveMode>()
        val lastRestoreScopes = mutableMapOf<String, Set<RestoreScope>?>()
    val lastRestoreTags = mutableMapOf<String, Set<String>?>()

        var lastCloudProgressCallback: ((Float) -> Unit)? = null

        override suspend fun readMetadata(
            asset: PhotoAssetRef,
            onCloudDownloadProgress: ((Float) -> Unit)?,
        ): PhotoMetadataBundle {
            readCalls += 1
            lastCloudProgressCallback = onCloudDownloadProgress
            nextReadAction?.invoke(asset)
            pendingReadGate?.await()
            return nextReadBundle?.invoke(asset) ?: PhotoMetadataBundle(
                asset = asset,
                structured = StructuredMetadata(dateTimeOriginal = "2026:01:01 12:00:00"),
                rawTags = emptyList(),
            )
        }

        override suspend fun requestWritePermission(assets: List<PhotoAssetRef>, mode: SaveMode): Boolean {
            writePermissionCalls += 1
            requestedPermissionModes += mode
            pendingPermissionGate?.await()
            permissionError?.let { throw it }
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
            restoreScopes: Set<RestoreScope>?,
            touchedRawTags: Set<String>?,
        ): SaveResult {
            restoreCalls += 1
            lastRestoreScopes[asset.id] = restoreScopes
            lastRestoreTags[asset.id] = touchedRawTags
            nextRestoreAction?.invoke(asset)
            return nextRestoreResult?.invoke(asset) ?: SaveResult(assetId = asset.id, success = true)
        }

        override suspend fun exportStaticPhoto(asset: PhotoAssetRef): SaveResult {
            exportStaticCalls += 1
            exportStaticGate?.await()
            return nextExportStaticResult?.invoke(asset)
                ?: SaveResult(assetId = asset.id, success = true, newAssetId = "static_${asset.id}")
        }
    }

    private fun asset(id: String) = PhotoAssetRef(
        id = id,
        uriOrPath = "content://media/external/images/media/$id",
        fileName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        canModifyOriginal = true,
    )

    /** 测试控制器统一入口：Unconfined 让挂起调用同步跑完，避免每个用例各写一遍 scope。 */
    /** 用「可取消的 scope」创建控制器，供「取消发生在写入中途」的用例精确触发取消。 */
    private fun newControllerWithScope(
        repository: FakeExifRepository,
        initialSaveModePreference: SaveModePreference = SaveModePreference.ASK_EVERY_TIME,
        historyStore: HistoryStore? = null,
    ): Pair<ExifEditorController, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repository,
            scope = scope,
            initialPickerMode = PhotoPickerMode.APPLICATION,
            initialSaveModePreference = initialSaveModePreference,
            historyStore = historyStore,
            onShowToast = {},
        )
        return controller to scope
    }

    /** 取消 scope 下正在运行的子协程（当前 apply 在 NonCancellable 中，不受影响）。 */
    private fun cancelActiveChildren(scope: CoroutineScope) {
        scope.coroutineContext[kotlinx.coroutines.Job]!!.children.forEach { it.cancel() }
    }

    private fun newController(
        repository: FakeExifRepository,
        initialPickerMode: PhotoPickerMode = PhotoPickerMode.APPLICATION,
        initialSaveModePreference: SaveModePreference = SaveModePreference.ASK_EVERY_TIME,
        historyStore: HistoryStore? = null,
        backgroundTaskGuard: BackgroundTaskGuard = NoOpBackgroundTaskGuard,
        clockEpochMs: () -> Long = { 1_765_000_000_000L },
        onShowToast: (String) -> Unit = {},
    ): ExifEditorController = ExifEditorController(
        repository = repository,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        initialPickerMode = initialPickerMode,
        initialSaveModePreference = initialSaveModePreference,
        historyStore = historyStore,
        backgroundTaskGuard = backgroundTaskGuard,
        clockEpochMs = clockEpochMs,
        onShowToast = onShowToast,
    )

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
        val controller = newController(
            repository = repo,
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
        val controller = newController(
            repository = repo,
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
        val controller = newController(
            repository = repo,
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
    fun loadAssetsCancellationStopsBatchResetsGuardAndSkipsNavigation() {
        val repo = FakeExifRepository()
        repo.nextReadAction = { a ->
            if (a.id == "1") throw CancellationException("cancelled")
        }
        val controller = newController(repo)
        var loadedCalled = false

        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = { loadedCalled = true })
        // 取消后不应继续读取第 2 张，也不应触发 onLoaded 导航副作用；isProcessing 必须复位
        assertEquals(1, repo.readCalls)
        assertFalse(loadedCalled)
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun partialFailureFreezesRetryTargetsAndAppendPreservesThemWithoutCollision() {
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

        // 追加新照片 4 时：清空顺序计划防新图撞时间，但保留旧失败项 2、3 的冻结目标时间
        controller.loadAssets(listOf(asset("4")), append = true, onLoaded = {})
        assertEquals(listOf("2", "3", "4"), controller.state.selectedBundles.map { it.asset.id })
        assertEquals("2026:01:01 12:00:10", controller.state.batchTimeRetryTargets["2"])
        assertEquals("2026:01:01 12:00:20", controller.state.batchTimeRetryTargets["3"])
        assertEquals(null, controller.state.batchTimePlan)
        assertTrue(controller.state.hasPendingChanges)

        // 继续保存：2、3 按冻结时间写入，4 没有未匹配之外的时间计划被跳过，不会与 1/2/3 撞时间
        val appliedTimes = mutableMapOf<String, String?>()
        repo.nextApplyResult = { a, patch, _ ->
            appliedTimes[a.id] = patch.newDateTimeOriginal
            SaveResult(assetId = a.id, success = true)
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        assertEquals(
            mapOf<String, String?>("2" to "2026:01:01 12:00:10", "3" to "2026:01:01 12:00:20"),
            appliedTimes,
        )
        assertTrue(controller.state.batchTimeRetryTargets.isEmpty())
    }

    @Test
    fun cloneExifSelectsTargetFromGalleryAndAppliesPatchWithSaveSheet() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            initialPickerMode = com.fmyron.exifbox.domain.PhotoPickerMode.APPLICATION,
            initialSaveModePreference = SaveModePreference.ASK_EVERY_TIME,
            onShowToast = { toasts += it },
        )

        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()

        var openedGallery = false
        controller.openCloneTargetPicker(
            photoPicker = null,
            hasGallerySource = true,
            onOpenGallery = { openedGallery = true },
        )
        assertTrue(openedGallery)

        var poppedGallery = false
        var loadedCalled = false
        controller.consumeGallerySelection(
            assets = listOf(asset("dst1"), asset("dst2")),
            onPopGallery = { poppedGallery = true },
            onLoaded = { loadedCalled = true },
        )
        assertTrue(poppedGallery)
        assertFalse(loadedCalled)
        assertEquals(listOf("dst1", "dst2"), controller.cloneTargetAssets.map { it.id })

        var completed = false
        val patch = MetadataPatch(newArtist = "张三", rawTagOverrides = mapOf("Make" to "Xiaomi"))
        controller.requestApplyClone(patch, onComplete = { completed = true })
        assertTrue(controller.showCloneSaveSheet)
        assertFalse(completed)

        controller.confirmCloneSave(SaveMode.MODIFY_ORIGINAL, onComplete = { completed = true })
        assertFalse(controller.showCloneSaveSheet)
        assertTrue(completed)
        assertEquals(1, repo.writePermissionCalls)
        assertEquals(2, repo.applyPatchCalls)
        assertEquals(listOf(SaveMode.MODIFY_ORIGINAL, SaveMode.MODIFY_ORIGINAL), repo.lastAppliedModes)
        assertEquals(listOf("克隆成功 2 张"), toasts)
        assertEquals(1, controller.state.historyBatches.size)
        val batch = controller.state.historyBatches.first()
        assertEquals("克隆", batch.badgeLabel)
        assertEquals(2, batch.photoCount)
        assertEquals(listOf("dst1", "dst2"), batch.snapshots.map { it.asset.id })
    }

    @Test
    fun cloneExifRespectsSaveAsNewPreferenceWithoutPrompt() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            initialSaveModePreference = SaveModePreference.SAVE_AS_NEW,
            onShowToast = { toasts += it },
        )
        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> = listOf(asset("dst"))
        }
        controller.openCloneExif()
        controller.openCloneTargetPicker(photoPicker = picker, hasGallerySource = false, onOpenGallery = {})
        assertEquals(listOf("dst"), controller.cloneTargetAssets.map { it.id })

        var completed = false
        controller.requestApplyClone(
            patch = MetadataPatch(newSoftware = "ExifBox"),
            onComplete = { completed = true },
        )
        assertFalse(controller.showCloneSaveSheet)
        assertTrue(completed)
        // 另存新图同样要申请写权限：Android 8/9 向 MediaStore 插入新图需要 WRITE_EXTERNAL_STORAGE
        assertEquals(1, repo.writePermissionCalls)
        assertEquals(listOf(SaveMode.SAVE_AS_NEW), repo.requestedPermissionModes)
        assertEquals(listOf(SaveMode.SAVE_AS_NEW), repo.lastAppliedModes)
        assertEquals(listOf("克隆成功"), toasts)
    }

    @Test
    fun cloneExifRejectsOrFiltersTargetSameAsSourcePhoto() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            initialPickerMode = com.fmyron.exifbox.domain.PhotoPickerMode.APPLICATION,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()

        // 仅选择原照片：应拒绝并提示
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(
            assets = listOf(asset("src")),
            onPopGallery = {},
            onLoaded = {},
        )
        assertTrue(controller.cloneTargetAssets.isEmpty())
        assertEquals(listOf("目标照片不能与当前原照片相同"), toasts)

        // 混合选择原照片与其他照片：自动排除原照片并提示
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(
            assets = listOf(asset("src"), asset("dst")),
            onPopGallery = {},
            onLoaded = {},
        )
        assertEquals(listOf("dst"), controller.cloneTargetAssets.map { it.id })
        assertEquals("已自动排除与原照片相同的照片", toasts.last())
    }

    @Test
    fun cloneExifRecoversProcessingFlagOnUnexpectedExceptionAndClearsOnSharedImport() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            initialPickerMode = com.fmyron.exifbox.domain.PhotoPickerMode.APPLICATION,
            initialSaveModePreference = SaveModePreference.ASK_EVERY_TIME,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(assets = listOf(asset("dst")), onPopGallery = {}, onLoaded = {})

        repo.nextApplyResult = { _, _, _ -> error("disk full") }
        controller.requestApplyClone(MetadataPatch(newArtist = "李四"), onComplete = {})
        assertTrue(controller.showCloneSaveSheet)

        controller.confirmCloneSave(SaveMode.SAVE_AS_NEW, onComplete = {})
        assertFalse(controller.state.isProcessing)
        assertEquals("克隆失败，disk full", toasts.last())

        // 分享导入应清理残留克隆状态与弹窗
        controller.requestApplyClone(MetadataPatch(newArtist = "李四"), onComplete = {})
        assertTrue(controller.showCloneSaveSheet)
        controller.handleSharedImport(assets = listOf(asset("shared")), onResetToRoot = {}, onLoaded = {})
        assertFalse(controller.showCloneSaveSheet)
        assertTrue(controller.cloneTargetAssets.isEmpty())
    }

    @Test
    fun cloneExifAllowsIosInPlaceOnlyForTimeOrLocationAndPreservesSelectedItemIds() {
        val iosRepo = FakeExifRepository(supportsInPlaceExifEdit = false)
        val controller = newController(
            repository = iosRepo,
            initialPickerMode = com.fmyron.exifbox.domain.PhotoPickerMode.APPLICATION,
            initialSaveModePreference = SaveModePreference.MODIFY_ORIGINAL,
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.updateCloneSelectedItemIds(setOf("DateTimeOriginal"))

        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(assets = listOf(asset("dst")), onPopGallery = {}, onLoaded = {})
        assertEquals(setOf("DateTimeOriginal"), controller.cloneSelectedItemIds)

        // 仅时间/位置克隆：iOS 允许原地修改，不弹保存方式弹窗
        var completed = false
        controller.requestApplyClone(
            patch = MetadataPatch(newDateTimeOriginal = "2026:05:01 12:00:00", syncAllTimeFields = false),
            onComplete = { completed = true },
        )
        assertFalse(controller.showCloneSaveSheet)
        assertTrue(completed)
        assertEquals(listOf(SaveMode.MODIFY_ORIGINAL), iosRepo.lastAppliedModes)

        // 包含非时间/位置字段（如 Artist）：iOS 禁用原地修改并弹出保存方式弹窗
        controller.requestApplyClone(
            patch = MetadataPatch(newArtist = "Alice"),
            onComplete = {},
        )
        assertTrue(controller.showCloneSaveSheet)
        assertFalse(controller.canModifyCloneTargets())
    }

    @Test
    fun saveRecoversProcessingFlagOnUnexpectedException() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applySingleTime("2026:02:02 08:00:00")

        // 写入路径抛出未预期异常：isProcessing 必须复位并给出可解释提示，不能卡死界面
        repo.nextApplyResult = { _, _, _ -> error("disk full") }
        controller.confirmSave(SaveMode.SAVE_AS_NEW)

        assertFalse(controller.state.isProcessing)
        assertTrue(controller.state.statusMessage!!.contains("disk full"))
        assertTrue(toasts.last().contains("disk full"))

        // 异常恢复后控制器应可继续工作（选区可加载、后续保存不再被 isProcessing 卡住）
        controller.loadAssets(listOf(asset("2")), onLoaded = {})
        assertEquals(listOf("2"), controller.state.selectedBundles.map { it.asset.id })
    }

    @Test
    fun cloneExifSkipsTargetWhenPreWriteSnapshotReadFails() {
        val repo = FakeExifRepository()
        val controller = newController(
            repository = repo,
            initialSaveModePreference = SaveModePreference.MODIFY_ORIGINAL,
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.openCloneTargetPicker(
            photoPicker = object : PlatformPhotoPicker {
                override suspend fun pickPhotos(): List<PhotoAssetRef> = listOf(asset("dst1"), asset("dst2"))
            },
            hasGallerySource = false,
            onOpenGallery = {},
        )
        repo.nextReadAction = { a ->
            if (a.id == "dst1") error("read failed")
        }

        var completed = false
        controller.requestApplyClone(
            patch = MetadataPatch(newArtist = "Alice"),
            onComplete = { completed = true },
        )
        assertFalse(completed)
        assertEquals(1, repo.applyPatchCalls)
        assertEquals(1, controller.state.historyBatches.size)
        assertEquals(1, controller.state.historyBatches.first().photoCount)
        assertEquals(listOf("dst2"), controller.state.historyBatches.first().snapshots.map { it.asset.id })
    }

    @Test
    fun saveAsNewAlsoRequestsWritePermission() {
        // Android 8/9 首次「存为新图」也需要 WRITE_EXTERNAL_STORAGE
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")

        controller.confirmSave(SaveMode.SAVE_AS_NEW)

        assertEquals(listOf(SaveMode.SAVE_AS_NEW), repo.requestedPermissionModes)
        assertEquals(1, repo.applyPatchCalls)
    }

    @Test
    fun cancellationDuringBatchWriteKeepsHistoryAndLeavesRemainingPhotos() {
        val repo = FakeExifRepository()
        val (controller, scope) = newControllerWithScope(repo)
        controller.loadAssets(listOf(asset("1"), asset("2"), asset("3")), onLoaded = {})
        controller.applyArtist("Alice")
        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "2") cancelActiveChildren(scope)
            SaveResult(assetId = a.id, success = true)
        }

        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 第 1、2 张都已提交（2 是提交后才被取消），必须都进历史；只有 3 留在选区
        assertEquals(1, controller.state.historyBatches.size)
        assertEquals(listOf("1", "2"), controller.state.historyBatches.first().snapshots.map { it.asset.id })
        assertEquals(listOf("3"), controller.state.selectedBundles.map { it.asset.id })
        assertFalse(controller.state.isProcessing)
        assertEquals(2, repo.applyPatchCalls)
    }

    @Test
    fun restoreOnlyReceivesScopesTouchedByTheBatch() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyLocation(39.9, 116.4)
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        val batch = controller.state.historyBatches.first()
        assertEquals(setOf(RestoreScope.LOCATION), batch.restoreScopes["1"])

        controller.restoreBatch(batch)
        assertEquals(setOf(RestoreScope.LOCATION), repo.lastRestoreScopes["1"])
        // 仅设置经纬度时只回写 4 个坐标标签，不扩张到整个 GPS 组
        assertEquals(ExifTagCatalog.GPS_COORDINATE_TAG_NAMES, repo.lastRestoreTags["1"])
    }

    @Test
    fun timeOnlyUndoOnlyRestoresTimeTags() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applySingleTime("2026:05:01 10:00:00")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        val batch = controller.state.historyBatches.first()
        controller.restoreBatch(batch)

        val tags = repo.lastRestoreTags["1"]
        assertNotNull(tags)
        // 写时间只会落这三个字段（OffsetTime*/SubSec* 从未写回，不该进入撤销面）
        assertEquals(setOf("DateTimeOriginal", "DateTimeDigitized", "DateTime"), tags)
        assertFalse("Artist" in tags)
        assertFalse("Software" in tags)
    }

    @Test
    fun timeOnlyUndoDoesNotCarryLocationScope() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applySingleTime("2026:02:02 08:00:00")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        val batch = controller.state.historyBatches.first()
        assertEquals(setOf(RestoreScope.TIME), batch.restoreScopes["1"])
    }

    @Test
    fun restoreRefreshesPhotosStillInSelection() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()
        val readsBeforeRestore = repo.readCalls

        controller.restoreBatch(batch)

        // 撤销成功后必须重读选区里的照片，否则编辑页继续显示撤销前的旧值
        assertEquals(readsBeforeRestore + 1, repo.readCalls)
        assertTrue(controller.state.historyBatches.first().reverted)
    }

    @Test
    fun suspendedSystemPickerBlocksReentry() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        val pickGate = CompletableDeferred<Unit>()
        var pickerCalls = 0
        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> {
                pickerCalls += 1
                pickGate.await()
                return listOf(asset("1"))
            }
        }

        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = {},
        )
        // 挂起窗口内 isProcessing 必须已置位：再次选图应被守卫拦下（此前该窗口完全不设防）
        assertTrue(controller.state.isProcessing)
        controller.openPhotoPicker(
            append = false,
            photoPicker = picker,
            hasGallerySource = false,
            onOpenGallery = {},
            onLoaded = {},
        )
        assertEquals(1, pickerCalls)

        pickGate.complete(Unit)
        assertFalse(controller.state.isProcessing)
        assertEquals(listOf("1"), controller.state.selectedBundles.map { it.asset.id })
    }

    @Test
    fun cloneBatchRecordsRestoreTagsToNarrowUndo() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(assets = listOf(asset("dst")), onPopGallery = {}, onLoaded = {})

        controller.requestApplyClone(MetadataPatch(newArtist = "张三"), onComplete = {})
        assertTrue(controller.showCloneSaveSheet)
        controller.confirmCloneSave(SaveMode.MODIFY_ORIGINAL, onComplete = {})

        // 克隆批次必须与保存路径同源地记录 restoreTags：
        // 否则撤销时按「快照全部可写标签」回写，覆盖后续批次改过的字段
        val batch = controller.state.historyBatches.first()
        assertEquals(setOf("Artist"), batch.restoreTags["dst"])
        assertEquals(setOf(RestoreScope.TAGS), batch.restoreScopes["dst"])

        controller.restoreBatch(batch)
        assertEquals(setOf("Artist"), repo.lastRestoreTags["dst"])
    }

    @Test
    fun cloneUnexpectedExceptionKeepsWrittenPhotosInHistory() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            initialSaveModePreference = SaveModePreference.MODIFY_ORIGINAL,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(
            assets = listOf(asset("dst1"), asset("dst2")),
            onPopGallery = {},
            onLoaded = {},
        )

        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "dst1") SaveResult(assetId = a.id, success = true) else error("disk full")
        }
        // MODIFY_ORIGINAL 偏好直接进入写入：dst1 成功、dst2 抛未预期异常
        controller.requestApplyClone(MetadataPatch(newArtist = "李四"), onComplete = {})

        // 未预期异常也要落成失败结果：已写入的 dst1 必须进历史，不能整批丢账
        assertFalse(controller.state.isProcessing)
        assertEquals(2, repo.applyPatchCalls)
        assertEquals(1, controller.state.historyBatches.size)
        assertEquals(listOf("dst1"), controller.state.historyBatches.first().snapshots.map { it.asset.id })
        assertTrue(toasts.last().contains("克隆失败"))
    }

    @Test
    fun cancelledRepickDrainsQueuedSharedImport() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})

        val permissionGate = CompletableDeferred<Unit>()
        repo.pendingPermissionGate = permissionGate
        var pickerCalls = 0
        val picker = object : PlatformPhotoPicker {
            override suspend fun pickPhotos(): List<PhotoAssetRef> {
                pickerCalls += 1
                return emptyList() // 用户在重选窗口里直接取消
            }
        }
        // 生产路径：授权成功后立刻拉起重选（iOS 的只读副本只能靠重选拿到可写 PHAsset）
        controller.requestAlbumAccessAndRepick(
            onGranted = {
                controller.openPhotoPicker(
                    append = false,
                    photoPicker = picker,
                    hasGallerySource = false,
                    onOpenGallery = {},
                    onLoaded = {},
                )
            },
        )
        assertTrue(controller.state.isProcessing)

        // 授权挂起期间到达的分享导入先排队
        controller.handleSharedImport(assets = listOf(asset("shared")), onResetToRoot = {}, onLoaded = {})
        // 队列里的分享不能提前生效，当前选区保持不动
        assertEquals(listOf("1"), controller.state.selectedBundles.map { it.asset.id })

        permissionGate.complete(Unit)
        // 授权成功 → 重选窗口真的打开了（守卫没把它拦下）→ 取消后队列必须立刻放行，
        // 而不是搁置到下一次保存/加载
        assertEquals(1, pickerCalls)
        assertEquals(listOf("shared"), controller.state.selectedBundles.map { it.asset.id })
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun deniedAlbumAccessStillDrainsQueuedSharedImport() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})

        val permissionGate = CompletableDeferred<Unit>()
        repo.pendingPermissionGate = permissionGate
        repo.grantWritePermission = false
        var granted = false
        controller.requestAlbumAccessAndRepick(onGranted = { granted = true })

        controller.handleSharedImport(assets = listOf(asset("shared")), onResetToRoot = {}, onLoaded = {})
        permissionGate.complete(Unit)

        // 用户拒绝授权：不会再有重选窗口，排队的分享导入也要放行
        assertFalse(granted)
        assertEquals(listOf("shared"), controller.state.selectedBundles.map { it.asset.id })
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun albumAccessRepickReportsFailureInsteadOfDenied() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("1")), onLoaded = {})

        // 授权宿主异常要按「失败原因」提示，不能一律当成用户拒绝
        repo.permissionError = RuntimeException("host crashed")
        controller.requestAlbumAccessAndRepick(onGranted = {})

        assertEquals("保存失败，host crashed", toasts.last())
    }

    @Test
    fun renamedSnapshotFollowsNewUriForUndo() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        val renamedUri = "content://com.android.externalstorage.documents/document/renamed_1.jpg"
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(assetId = a.id, success = true, newAssetId = renamedUri)
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // SAF 重命名换了 URI：历史快照必须跟随新 URI，否则撤销回写打到已失效的地址
        val batch = controller.state.historyBatches.first()
        assertEquals(renamedUri, batch.snapshots.first().asset.uriOrPath)
        assertEquals(renamedUri, batch.snapshots.first().asset.id)

        controller.restoreBatch(batch)
        // 撤销的 scopes/tags 映射按快照（新 URI）键查找，也要能对上
        assertEquals(renamedUri, repo.lastRestoreScopes.keys.first())
        assertEquals(setOf("Artist"), repo.lastRestoreTags[renamedUri])
    }

    @Test
    fun saveRefreshFailureSurfacesWarningInsteadOfSilence() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(
            repository = repo,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")

        // 保存全部成功，但收尾重读失败：必须以警告呈现，不能静默显示旧值
        repo.nextReadAction = { a -> if (a.id == "1") error("refresh boom") }
        repo.nextApplyResult = { a, _, _ -> SaveResult(assetId = a.id, success = true) }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        assertTrue(controller.state.statusMessage.orEmpty().contains("刷新"))
        assertTrue(toasts.last().contains("刷新"))
    }

    @Test
    fun restorePermissionDeniedLeavesBatchPending() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()

        repo.grantWritePermission = false
        controller.restoreBatch(batch)

        // 拒权时一张都没恢复：批次不能标记为已撤销，否则用户再也点不了重试
        assertEquals(0, repo.restoreCalls)
        assertFalse(controller.state.historyBatches.first().reverted)
        assertFalse(controller.state.isProcessing)
        assertTrue(controller.state.statusMessage.orEmpty().contains("未获得写入权限"))
    }

    @Test
    fun restoreContinuesAfterUnexpectedExceptionAndMarksPartial() {
        val repo = FakeExifRepository()
        val store = InMemoryHistoryStore()
        val controller = newController(repo, historyStore = store)
        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()

        // 第一张抛未预期异常：不能中断整批，第二张仍要恢复，且批次不能被标成「已撤销」
        repo.nextRestoreAction = { a -> if (a.id == "1") error("restore boom") }
        controller.restoreBatch(batch)

        assertEquals(2, repo.restoreCalls)
        assertFalse(controller.state.historyBatches.first().reverted)
        assertFalse(controller.state.isProcessing)
        assertTrue(controller.state.statusMessage.orEmpty().contains("撤销部分失败"))

        val retriedIds = mutableListOf<String>()
        val retryRepo = FakeExifRepository()
        retryRepo.nextRestoreAction = { retriedIds += it.id }
        val restarted = newController(retryRepo, historyStore = store)
        val persisted = restarted.state.historyBatches.single()
        assertEquals(setOf("2"), persisted.restoredAssetIds)
        restarted.restoreBatch(persisted)
        assertEquals(listOf("1"), retriedIds)
        assertTrue(restarted.state.historyBatches.single().reverted)
    }

    @Test
    fun renameInLaterBatchMigratesEarlierBatchUriForUndo() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})

        // Batch 1：修改作者（此时还是旧 URI）
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // Batch 2：保存并触发 SAF 重命名换了新 URI
        val renamedUri = "content://com.android.externalstorage.documents/document/renamed_1.jpg"
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(assetId = a.id, success = true, newAssetId = renamedUri)
        }
        controller.applySoftware("ExifBox")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 撤销更早的 Batch 1 时，快照和 restoreScopes/restoreTags 都必须已迁移到新 URI
        val earlierBatch = controller.state.historyBatches.last()
        assertEquals(renamedUri, earlierBatch.snapshots.single().asset.uriOrPath)
        assertEquals(renamedUri, earlierBatch.snapshots.single().asset.id)
        controller.restoreBatch(earlierBatch)

        assertEquals(renamedUri, repo.lastRestoreScopes.keys.first())
        assertEquals(setOf("Artist"), repo.lastRestoreTags[renamedUri])
    }

    @Test
    fun saveAsNewDoesNotRetargetEarlierHistory() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})

        // Batch 1：修改原图作者
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val originalSnapshot = controller.state.historyBatches.first().snapshots.single().asset
        val originalUri = originalSnapshot.uriOrPath
        val originalId = originalSnapshot.id

        // 另存为新图：仓库返回副本 URI（Android 与 iOS 都这样返回 newAssetId）
        repo.nextApplyResult = { a, _, _ ->
            SaveResult(assetId = a.id, success = true, newAssetId = "content://media/external/images/media/999")
        }
        controller.applySoftware("ExifBox")
        controller.confirmSave(SaveMode.SAVE_AS_NEW)

        // 另存不改原图：历史批次的撤销目标必须仍是原图，不能被迁到副本上
        val batch = controller.state.historyBatches.first()
        assertEquals(originalUri, batch.snapshots.single().asset.uriOrPath)
        assertEquals(originalId, batch.snapshots.single().asset.id)
    }

    @Test
    fun lateCloudDownloadProgressAfterCompletionOrCancelIsIgnored() {
        val repo = FakeExifRepository()
        val controller = newController(repo)

        // 1. 加载完成后晚到的进度回调不能把 cloudDownloadProgress 写回非空
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        assertEquals(null, controller.state.cloudDownloadProgress)
        repo.lastCloudProgressCallback?.invoke(0.95f)
        assertEquals(null, controller.state.cloudDownloadProgress)

        // 2. 加载取消后晚到的进度回调同样必须被旧令牌拦截
        repo.nextReadAction = { throw CancellationException("cancelled") }
        controller.loadAssets(listOf(asset("2")), onLoaded = {})
        assertEquals(null, controller.state.cloudDownloadProgress)
        repo.lastCloudProgressCallback?.invoke(0.5f)
        assertEquals(null, controller.state.cloudDownloadProgress)
    }

    @Test
    fun cancelledBatchPlanFreezesRemainingTimesForRetry() {
        val repo = FakeExifRepository()
        val (controller, scope) = newControllerWithScope(repo)
        controller.loadAssets(listOf(asset("1"), asset("2"), asset("3")), onLoaded = {})
        controller.applyBatchTimePlan(
            BatchTimePlan(mode = BatchTimeMode.SEQUENTIAL, baseDateTime = "2026:01:01 12:00:00", stepSeconds = 10),
        )

        val applied = mutableMapOf<String, String?>()
        repo.nextApplyResult = { a, patch, _ ->
            applied[a.id] = patch.newDateTimeOriginal
            if (a.id == "2") cancelActiveChildren(scope)
            SaveResult(assetId = a.id, success = true)
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        // 1、2 都已提交并进历史；取消只拦住 3
        assertEquals(listOf("3"), controller.state.selectedBundles.map { it.asset.id })

        repo.nextApplyResult = { a, patch, _ ->
            applied[a.id] = patch.newDateTimeOriginal
            SaveResult(assetId = a.id, success = true)
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 重试必须继续用原来的序号：2 → 12:00:10、3 → 12:00:20，不能从基准重新编号和已写入的第 1 张撞时间
        assertEquals("2026:01:01 12:00:00", applied["1"])
        assertEquals("2026:01:01 12:00:10", applied["2"])
        assertEquals("2026:01:01 12:00:20", applied["3"])
    }

    @Test
    fun cloneCancellationKeepsWrittenPhotosAndClearsStaleStatus() {
        val repo = FakeExifRepository()
        val (controller, scope) = newControllerWithScope(
            repo,
            initialSaveModePreference = SaveModePreference.MODIFY_ORIGINAL,
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(
            assets = listOf(asset("dst1"), asset("dst2")),
            onPopGallery = {},
            onLoaded = {},
        )

        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "dst2") cancelActiveChildren(scope)
            SaveResult(assetId = a.id, success = true)
        }
        controller.requestApplyClone(MetadataPatch(newArtist = "李四"), onComplete = {})

        // 已提交的 dst1、dst2 都要留在历史里，且不能停在「正在克隆…」的文案上
        assertEquals(1, controller.state.historyBatches.size)
        assertEquals(listOf("dst1", "dst2"), controller.state.historyBatches.first().snapshots.map { it.asset.id })
        assertNull(controller.state.statusMessage)
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun sharedImportEventIsHandledOnlyOncePerEventId() {
        val repo = FakeExifRepository()
        val controller = newController(repo)

        controller.handleSharedImport(listOf(asset("a")), onResetToRoot = {}, onLoaded = {}, eventId = 7L)
        assertEquals(listOf("a"), controller.state.selectedBundles.map { it.asset.id })

        // 用户在会话里继续编辑
        controller.applyArtist("Alice")

        // 切主题等重组会重放同一事件：不能静默重置当前编辑会话
        controller.handleSharedImport(listOf(asset("a")), onResetToRoot = {}, onLoaded = {}, eventId = 7L)
        assertEquals("Alice", controller.state.pendingPatch.newArtist)
        assertEquals(listOf("a"), controller.state.selectedBundles.map { it.asset.id })

        // 新事件仍然照常接管
        controller.handleSharedImport(listOf(asset("b")), onResetToRoot = {}, onLoaded = {}, eventId = 8L)
        assertEquals(listOf("b"), controller.state.selectedBundles.map { it.asset.id })
    }

    @Test
    fun replayedSharedImportAfterLeavingEditorDoesNotReopenIt() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        var openedCount = 0

        controller.handleSharedImport(
            listOf(asset("a")),
            onResetToRoot = {},
            onLoaded = { openedCount += 1 },
            eventId = 3L,
        )
        assertEquals(1, openedCount)
        assertEquals(listOf("a"), controller.state.selectedBundles.map { it.asset.id })

        // 保存后退出编辑：用户已经回到首页
        controller.discardEditorAndHome(onNavigateHome = {})
        assertTrue(controller.state.selectedBundles.isEmpty())

        // 切主题会重建主题内容子树并重放同一个事件：不能再把用户拉回编辑页
        controller.handleSharedImport(
            listOf(asset("a")),
            onResetToRoot = {},
            onLoaded = { openedCount += 1 },
            eventId = 3L,
        )
        assertEquals(1, openedCount)
        assertTrue(controller.state.selectedBundles.isEmpty())
    }

    @Test
    fun saveAsNewPermissionDenialKeepsSelectionAndClearsProcessing() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(repo, onShowToast = { toasts += it })
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")

        repo.grantWritePermission = false
        controller.confirmSave(SaveMode.SAVE_AS_NEW)

        assertEquals(listOf(SaveMode.SAVE_AS_NEW), repo.requestedPermissionModes)
        assertEquals(0, repo.applyPatchCalls)
        assertFalse(controller.state.isProcessing)
        assertEquals("保存失败，未获得写入相册的权限", toasts.last())
    }

    @Test
    fun restoreCancellationKeepsBatchPendingAndResetsProcessing() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()

        // 第一张撤销时被取消：不能把整批标记成「已撤销」，守卫也要复位
        repo.nextRestoreAction = { a -> if (a.id == "1") throw CancellationException("cancelled") }
        controller.restoreBatch(batch)

        assertEquals(1, repo.restoreCalls)
        assertFalse(controller.state.historyBatches.first().reverted)
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun cancellationAfterRestoreCommitRecordsThePhotoAndStopsBeforeNext() {
        val repo = FakeExifRepository()
        val store = InMemoryHistoryStore()
        val (controller, scope) = newControllerWithScope(repo, historyStore = store)
        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        repo.nextRestoreAction = {
            cancelActiveChildren(scope)
            // 模拟平台已提交写入，返回结果前检查协程是否取消。
            currentCoroutineContext().ensureActive()
        }
        controller.restoreBatch(controller.state.historyBatches.single())

        assertEquals(1, repo.restoreCalls)
        assertFalse(controller.state.isProcessing)
        val restarted = newController(FakeExifRepository(), historyStore = store)
        val persisted = restarted.state.historyBatches.single()
        assertFalse(persisted.reverted)
        assertEquals(setOf("1"), persisted.restoredAssetIds)
        assertEquals(listOf("2"), persisted.pendingRestoreSnapshots.map { it.asset.id })
    }

    @Test
    fun undoOlderConflictingBatchIsBlockedUntilNewerBatchReverted() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(repo, onShowToast = { toasts += it })
        controller.loadAssets(listOf(asset("1")), onLoaded = {})

        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        controller.applyArtist("Bob")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        val newerBatch = controller.state.historyBatches[0]
        val olderBatch = controller.state.historyBatches[1]

        // 先撤销较旧的批次 1 应被拦截，避免把批次 2 的 Bob 静默覆盖
        controller.restoreBatch(olderBatch)
        assertEquals(0, repo.restoreCalls)
        assertFalse(controller.state.historyBatches[1].reverted)
        assertTrue(toasts.last().contains("较新"))

        // 先撤销较新批次 2，再撤销批次 1 应放行
        controller.restoreBatch(newerBatch)
        assertEquals(1, repo.restoreCalls)
        assertTrue(controller.state.historyBatches[0].reverted)

        controller.restoreBatch(controller.state.historyBatches[1])
        assertEquals(2, repo.restoreCalls)
        assertTrue(controller.state.historyBatches[1].reverted)
    }

    @Test
    fun restoreWithPartialRestoreWarningMarksPartiallyReverted() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(repo, onShowToast = { toasts += it })
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.confirmPrivacyClean(setOf(com.fmyron.exifbox.domain.PrivacyCleanOption.ALL_METADATA))
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        repo.nextRestoreResult = { a ->
            SaveResult(
                assetId = a.id,
                success = true,
                warningMessage = "部分原始标签为只读或二进制格式，无法恢复原值（UserComment）",
                partialRestore = true,
            )
        }
        controller.restoreBatch(controller.state.historyBatches.first())

        val updated = controller.state.historyBatches.first()
        assertTrue(updated.reverted)
        assertTrue(updated.partiallyReverted)
        assertTrue(toasts.last().contains("UserComment"))
    }

    @Test
    fun persistsHistoryAcrossControllerRestartAndPrunesExpired() {
        var now = 1_765_000_000_000L
        val store = InMemoryHistoryStore()

        // 进程 1：保存两次原图修改（间隔 31 天，第一条在重启后会过期被裁剪）
        val repo1 = FakeExifRepository()
        val controller1 = newController(repo1, historyStore = store, clockEpochMs = { now })
        controller1.loadAssets(listOf(asset("1")), onLoaded = {})
        controller1.applyArtist("OldAlice")
        controller1.confirmSave(SaveMode.MODIFY_ORIGINAL)

        now += HistoryRetentionPolicy.MAX_AGE_MS + 60_000L
        controller1.applyArtist("NewAlice")
        controller1.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertEquals(1, controller1.state.historyBatches.size)
        val savedBatchId = controller1.state.historyBatches.single().batchId

        // 进程 2：模拟重启，历史从 store 恢复并可直接撤销，撤销状态同步落盘
        val repo2 = FakeExifRepository()
        val controller2 = newController(repo2, historyStore = store, clockEpochMs = { now })
        assertEquals(listOf(savedBatchId), controller2.state.historyBatches.map { it.batchId })
        assertFalse(controller2.state.historyBatches.single().reverted)

        controller2.restoreBatch(controller2.state.historyBatches.single())
        assertTrue(controller2.state.historyBatches.single().reverted)

        // 进程 3：再次重启，已撤销标记持久保留
        val controller3 = newController(FakeExifRepository(), historyStore = store, clockEpochMs = { now })
        assertTrue(controller3.state.historyBatches.single().reverted)
    }

    @Test
    fun backgroundExpiringPausesSaveKeepsHistoryAndFreezesRemaining() {
        val repo = FakeExifRepository()
        val store = InMemoryHistoryStore()
        val toasts = mutableListOf<String>()
        var expiring = false
        var finishCalls = 0
        val progressLog = mutableListOf<Pair<Int, Int>>()

        val guard = object : BackgroundTaskGuard {
            override fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession =
                object : BackgroundTaskSession {
                    override val isExpiring: Boolean get() = expiring
                    override fun updateProgress(completed: Int, total: Int) {
                        progressLog += completed to total
                    }
                    override fun finish() {
                        finishCalls += 1
                    }
                }
        }

        val controller = newController(
            repository = repo,
            historyStore = store,
            backgroundTaskGuard = guard,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("1"), asset("2"), asset("3")), onLoaded = {})
        controller.applyBatchTimePlan(
            BatchTimePlan(
                mode = BatchTimeMode.SEQUENTIAL,
                baseDateTime = "2026:05:01 10:00:00",
                stepSeconds = 10,
            ),
        )
        // 写完第 1 张后系统发出后台时间耗尽信号
        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "1") expiring = true
            SaveResult(assetId = a.id, success = true)
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        assertEquals(1, finishCalls)
        assertEquals(listOf(1 to 3), progressLog)
        // 第 1 张已进历史并持久化，第 2、3 张留在选区且时间已冻结
        assertEquals(1, controller.state.historyBatches.size)
        assertEquals(listOf("1"), controller.state.historyBatches.single().snapshots.map { it.asset.id })
        assertEquals(listOf("2", "3"), controller.state.selectedBundles.map { it.asset.id })
        assertEquals("2026:05:01 10:00:10", controller.state.batchTimeRetryTargets["2"])
        assertEquals("2026:05:01 10:00:20", controller.state.batchTimeRetryTargets["3"])
        assertFalse(controller.state.isProcessing)
        assertTrue(toasts.last().contains("安全暂停"))
    }

    @Test
    fun backgroundExpiringPausesRestoreWithoutMarkingReverted() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        var expiring = false
        var finishCalls = 0
        val guard = object : BackgroundTaskGuard {
            override fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession =
                object : BackgroundTaskSession {
                    override val isExpiring: Boolean get() = expiring
                    override fun updateProgress(completed: Int, total: Int) = Unit
                    override fun finish() {
                        finishCalls += 1
                    }
                }
        }

        val controller = newController(
            repository = repo,
            backgroundTaskGuard = guard,
            onShowToast = { toasts += it },
        )
        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 撤销第 1 张后触发后台过期：停步且不能标为已撤销
        repo.nextRestoreAction = { a -> if (a.id == "1") expiring = true }
        controller.restoreBatch(controller.state.historyBatches.first())

        assertEquals(2, finishCalls) // 保存 1 次 + 撤销 1 次
        assertEquals(1, repo.restoreCalls)
        assertFalse(controller.state.historyBatches.first().reverted)
        assertFalse(controller.state.isProcessing)
        assertTrue(toasts.last().contains("安全暂停"))
    }

    @Test
    fun restoreBatchSkipsWhenNoPendingSnapshotsRemain() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val alreadyRestoredBatch = HistoryBatchSummary(
            batchId = "batch_done",
            title = "IMG_1.jpg",
            timestampLabel = "2026-12-01 09:00",
            createdAtEpochMs = 1_765_000_000_000L,
            photoCount = 1,
            reverted = false,
            snapshots = listOf(
                PhotoMetadataBundle(
                    asset = asset("1"),
                    structured = StructuredMetadata(),
                    rawTags = emptyList(),
                ),
            ),
            restoredAssetIds = setOf("1"),
        )
        val store = InMemoryHistoryStore(listOf(alreadyRestoredBatch))
        val controller = newController(
            repository = repo,
            historyStore = store,
            onShowToast = { toasts += it },
        )

        controller.restoreBatch(alreadyRestoredBatch)

        assertEquals(0, repo.restoreCalls)
        assertFalse(controller.state.isProcessing)
        assertTrue(toasts.isEmpty())
    }

    @Test
    fun cancelledScopeStillPersistsAlreadyWrittenHistory() {
        val repo = FakeExifRepository()
        val store = InMemoryHistoryStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
            historyStore = store,
            clockEpochMs = { 1_765_000_000_000L },
        )
        controller.loadAssets(listOf(asset("1"), asset("2")), onLoaded = {})
        controller.applyArtist("Alice")

        // 写完第 1 张、进入第 2 张时模拟整个页面 scope 被取消（如退后台杀页面）
        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "2") {
                scope.cancel()
                throw CancellationException("scope cancelled")
            }
            SaveResult(assetId = a.id, success = true)
        }
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 重启新 controller 读取 store：第 1 张的历史必须已成功落盘，不能因为 scope 取消丢失
        val restarted = newController(FakeExifRepository(), historyStore = store)
        assertEquals(1, restarted.state.historyBatches.size)
        assertEquals(listOf("1"), restarted.state.historyBatches.single().snapshots.map { it.asset.id })
    }

    @Test
    fun saveDuringSlowColdStartHistoryLoadDoesNotOverwriteOldHistory() {
        val loadGate = CompletableDeferred<Unit>()
        val now = 1_765_000_000_000L
        val existingBatch = HistoryBatchSummary(
            batchId = "batch_old",
            title = "OLD.jpg",
            timestampLabel = "2026-12-01 09:00",
            createdAtEpochMs = now - 86_400_000L,
            photoCount = 1,
            reverted = false,
            snapshots = listOf(
                PhotoMetadataBundle(
                    asset = asset("old"),
                    structured = StructuredMetadata(dateTimeOriginal = "2026:01:01 12:00:00"),
                    rawTags = emptyList(),
                ),
            ),
        )
        var persisted: List<HistoryBatchSummary> = listOf(existingBatch)
        val slowStore = object : HistoryStore {
            override suspend fun load(): HistoryLoadResult {
                loadGate.await()
                return HistoryLoadResult.Loaded(persisted)
            }

            override suspend fun saveBatches(batches: List<HistoryBatchSummary>) {
                persisted = batches
            }
        }

        val repo = FakeExifRepository()
        val controller = newController(repo, historyStore = slowStore, clockEpochMs = { now })
        // 冷启动尚未加载完就立即保存新批次
        controller.loadAssets(listOf(asset("new")), onLoaded = {})
        controller.applyArtist("Bob")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 放行冷启动加载：最终内存与磁盘都必须同时保留新批次和旧批次
        loadGate.complete(Unit)
        assertEquals(2, controller.state.historyBatches.size)
        assertEquals(2, persisted.size)
        assertTrue(persisted.any { it.batchId == "batch_old" })
        assertTrue(persisted.any { it.snapshots.single().asset.id == "new" })
    }

    @Test
    fun clearHistoryEmptiesStateAndPersistsToStore() {
        val store = InMemoryHistoryStore()
        val repo = FakeExifRepository()
        val controller = newController(repo, historyStore = store)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertEquals(1, controller.state.historyBatches.size)

        controller.clearHistory()
        assertTrue(controller.state.historyBatches.isEmpty())

        // 重启后历史仍为空（已同步落盘清空）
        val restarted = newController(FakeExifRepository(), historyStore = store)
        assertTrue(restarted.state.historyBatches.isEmpty())
    }

    private class FakeBackgroundTaskSession : BackgroundTaskSession {
        var expiring = false
        var finished = false
        override val isExpiring: Boolean get() = expiring
        override fun updateProgress(completed: Int, total: Int) = Unit
        override fun finish() {
            finished = true
        }
    }

    private class FakeBackgroundTaskGuard : BackgroundTaskGuard {
        val session = FakeBackgroundTaskSession()
        override fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession = session
    }

    @Test
    fun clonePauseKeepsFailedAndUnprocessedTargets() {
        val repo = FakeExifRepository()
        val guard = FakeBackgroundTaskGuard()
        val controller = newController(
            repo,
            initialSaveModePreference = SaveModePreference.MODIFY_ORIGINAL,
            backgroundTaskGuard = guard,
        )
        controller.loadAssets(listOf(asset("src")), onLoaded = {})
        controller.openCloneExif()
        controller.openCloneTargetPicker(photoPicker = null, hasGallerySource = true, onOpenGallery = {})
        controller.consumeGallerySelection(
            assets = listOf(asset("dst1"), asset("dst2")),
            onPopGallery = {},
            onLoaded = {},
        )

        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "dst1") {
                guard.session.expiring = true
                SaveResult(assetId = a.id, success = false, errorMessage = "写入失败")
            } else {
                SaveResult(assetId = a.id, success = true)
            }
        }
        controller.requestApplyClone(MetadataPatch(newArtist = "李四"), onComplete = {})

        // 后台到期暂停：失败项与还没处理的目标都要留在集合里，否则重试时它们静默消失
        assertEquals(listOf("dst1", "dst2"), controller.cloneTargetAssets.map { it.id })
        assertFalse(controller.state.isProcessing)
        assertTrue(guard.session.finished)
    }

    @Test
    fun restoreFailureIsShownOnHistoryPageAndAsToast() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = newController(repo, onShowToast = { toasts += it })
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()

        repo.nextRestoreResult = { a -> SaveResult(assetId = a.id, success = false, errorMessage = "写回被拒绝") }
        controller.restoreBatch(batch)

        assertTrue(controller.state.historyNotice?.contains("写回被拒绝") == true)
        assertTrue(toasts.isNotEmpty())
        assertFalse(controller.state.historyBatches.first().reverted)
    }

    @Test
    fun restorePermissionDeniedIsVisibleOnHistoryPage() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()

        repo.grantWritePermission = false
        controller.restoreBatch(batch)

        assertTrue(controller.state.historyNotice != null)
        assertFalse(controller.state.historyBatches.first().reverted)
    }

    private class ScriptedHistoryStore(
        val loadResult: HistoryLoadResult? = null,
        var failSaves: Boolean = false,
    ) : HistoryStore {
        var saved: List<HistoryBatchSummary> = emptyList()
        var saveCalls = 0
        var loadCalls = 0

        override suspend fun load(): HistoryLoadResult {
            loadCalls += 1
            return loadResult ?: HistoryLoadResult.Missing
        }

        override suspend fun saveBatches(batches: List<HistoryBatchSummary>) {
            saveCalls += 1
            if (failSaves) throw IllegalStateException("disk full")
            saved = batches
        }
    }

    @Test
    fun cancelledHistoryReadDoesNotReportCorruption() {
        val store = object : HistoryStore {
            override suspend fun load(): HistoryLoadResult = throw CancellationException("cancelled")
            override suspend fun saveBatches(batches: List<HistoryBatchSummary>) = Unit
        }
        val controller = newController(FakeExifRepository(), historyStore = store)
        assertEquals(null, controller.state.historyNotice)
    }

    @Test
    fun unreadableHistoryIsKeptAndReportedWithoutCorruption() {
        val store = ScriptedHistoryStore(loadResult = HistoryLoadResult.Unreadable)
        val controller = newController(FakeExifRepository(), historyStore = store)
        assertTrue(controller.state.historyNotice.orEmpty().contains("暂时无法读取"))
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val readWarning = controller.state.historyNotice
        controller.restoreBatch(controller.state.historyBatches.single())
        assertTrue(controller.state.historyBatches.single().reverted)
        assertEquals(readWarning, controller.state.historyNotice)
        assertEquals(0, store.saveCalls)
    }

    @Test
    fun corruptedHistoryIsQuarantinedAndNotTreatedAsEmptyHistory() {
        val store = ScriptedHistoryStore(loadResult = HistoryLoadResult.Corrupted("/tmp/history.corrupt-1"))
        val repo = FakeExifRepository()
        val controller = newController(repo, historyStore = store)

        // 读不出来但要能提示：历史页有可见说明，而不是一片空白
        assertTrue(controller.state.historyNotice?.contains("/tmp/history.corrupt-1") == true)

        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 坏文件已被隔离，新记录照常落盘
        assertEquals(1, store.saveCalls)
        assertTrue(store.saved.single().snapshots.single().asset.id == "1")
    }

    @Test
    fun unquarantinedHistoryIsNotOverwrittenOnSave() {
        val store = ScriptedHistoryStore(loadResult = HistoryLoadResult.Corrupted(null))
        val repo = FakeExifRepository()
        val controller = newController(repo, historyStore = store)

        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 读不出来又没能备份：宁可本次不落盘，也不能覆盖磁盘上唯一一份旧记录
        assertEquals(0, store.saveCalls)
        assertTrue(controller.state.historyNotice != null)
    }

    @Test
    fun historyPersistFailureIsSurfacedInsteadOfSwallowed() {
        val store = ScriptedHistoryStore(failSaves = true)
        val repo = FakeExifRepository()
        val controller = newController(repo, historyStore = store)

        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        assertEquals(1, store.saveCalls)
        assertTrue(controller.state.historyNotice != null)
    }

    @Test
    fun sharedImportIsSettledOnlyAfterLoadFinishes() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        val gate = CompletableDeferred<Unit>()
        repo.pendingReadGate = gate
        var loaded = false
        val settled = mutableListOf<List<String>>()

        controller.handleSharedImport(
            assets = listOf(asset("a")),
            onResetToRoot = {},
            onLoaded = { loaded = true },
            eventId = 1L,
            onHandled = { assets -> settled += assets.map { it.id } },
        )

        // 入队/开始读取都不算消费：iOS 只有拿到这个回调才写去重名单
        assertTrue(settled.isEmpty())
        assertFalse(loaded)

        gate.complete(Unit)
        assertEquals(listOf(listOf("a")), settled)
        assertTrue(loaded)
    }

    @Test
    fun sharedImportIsSettledEvenWhenEveryPhotoFailsToLoad() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        repo.nextReadAction = { throw IllegalStateException("unreadable") }
        var loaded = false
        var settledCount = 0

        controller.handleSharedImport(
            assets = listOf(asset("a"), asset("b")),
            onResetToRoot = {},
            onLoaded = { loaded = true },
            eventId = 2L,
            onHandled = { settledCount += 1 },
        )

        // 全部读取失败也要结算：这些文件重投也不会成功，确认后交给 TTL 清理，避免每次启动重复弹
        assertEquals(1, settledCount)
        assertFalse(loaded)
        assertTrue(controller.state.selectedBundles.isEmpty())
    }

    @Test
    fun exportStaticPhotoOnlyAvailableForSingleMotionPhoto() {
        val repo = FakeExifRepository()
        val controller = newController(repo)

        // 普通静态照片：不展示入口，直接调用不触发导出
        controller.loadAssets(listOf(asset("normal")), onLoaded = {})
        assertFalse(controller.state.canExportStaticPhoto)
        controller.exportStaticPhoto()
        assertEquals(0, repo.exportStaticCalls)

        // 单张动态照片：展示入口
        val motionAsset = asset("motion").copy(isLiveOrMotionPhoto = true)
        controller.loadAssets(listOf(motionAsset), onLoaded = {})
        assertTrue(controller.state.canExportStaticPhoto)

        // 多选模式（即使含动态照片）：不展示单图底部入口，直接调用不触发导出
        controller.loadAssets(listOf(motionAsset, asset("other")), onLoaded = {})
        assertFalse(controller.state.canExportStaticPhoto)
        controller.exportStaticPhoto()
        assertEquals(0, repo.exportStaticCalls)
    }

    @Test
    fun exportStaticPhotoSucceedsDirectlyAndKeepsPendingEditsIntact() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = ExifEditorController(
            repository = repo,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            onShowToast = { toasts += it },
        )
        val motionAsset = asset("m1").copy(isLiveOrMotionPhoto = true)
        controller.loadAssets(listOf(motionAsset), onLoaded = {})
        controller.applyArtist("Alice")

        controller.exportStaticPhoto()

        assertFalse(controller.state.isProcessing)
        assertEquals(listOf(SaveMode.SAVE_AS_NEW), repo.requestedPermissionModes)
        assertEquals(1, repo.exportStaticCalls)
        // 独立导出静态图不清空用户当前未保存的 EXIF 草稿
        assertEquals("Alice", controller.state.pendingPatch.newArtist)
        assertTrue(controller.state.statusMessage?.contains("已导出为新的静态照片") == true)
        assertEquals(
            listOf(
                "提示：导出基于原图，不含当前未保存的 EXIF 修改",
                "已导出为新的静态照片",
            ),
            toasts,
        )
    }

    @Test
    fun exportStaticPhotoWithoutPendingChangesDoesNotShowHint() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = ExifEditorController(
            repository = repo,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            onShowToast = { toasts += it },
        )
        controller.loadAssets(
            listOf(asset("m5").copy(isLiveOrMotionPhoto = true)),
            onLoaded = {},
        )

        controller.exportStaticPhoto()

        assertEquals(listOf("已导出为新的静态照片"), toasts)
    }

    @Test
    fun confirmExportStaticPhotoHandlesPermissionDeniedAndError() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val controller = ExifEditorController(
            repository = repo,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            onShowToast = { toasts += it },
        )
        val motionAsset = asset("m2").copy(isLiveOrMotionPhoto = true)
        controller.loadAssets(listOf(motionAsset), onLoaded = {})

        // 1. 权限被拒
        repo.grantWritePermission = false
        controller.exportStaticPhoto()
        assertEquals(0, repo.exportStaticCalls)
        assertFalse(controller.state.isProcessing)
        assertTrue(toasts.last().contains("权限"))

        // 2. 格式不支持或导出失败
        repo.grantWritePermission = true
        repo.nextExportStaticResult = {
            SaveResult(
                assetId = it.id,
                success = false,
                errorMessage = "当前动态照片封装格式暂不支持无损剥离",
            )
        }
        controller.exportStaticPhoto()
        assertEquals(1, repo.exportStaticCalls)
        assertFalse(controller.state.isProcessing)
        assertTrue(controller.state.statusMessage?.contains("暂不支持无损剥离") == true)
        assertTrue(toasts.last().contains("暂不支持无损剥离"))

        // 3. 导出成功但带 XMP 清理警告时，Toast 同步透出警告
        repo.nextExportStaticResult = {
            SaveResult(
                assetId = it.id,
                success = true,
                newAssetId = "static_${it.id}",
                warningMessage = "静态图已导出，但动态照片 XMP 标记可能未完全清理",
            )
        }
        controller.exportStaticPhoto()
        assertFalse(controller.state.isProcessing)
        assertTrue(controller.state.statusMessage?.contains("XMP 标记可能未完全清理") == true)
        assertTrue(toasts.last().contains("XMP 标记可能未完全清理"))
    }

    @Test
    fun cancelledScopeStillPublishesCommittedExportResult() {
        val repo = FakeExifRepository()
        val exportGate = CompletableDeferred<Unit>()
        repo.exportStaticGate = exportGate
        val toasts = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
            onShowToast = { toasts += it },
        )
        val motionAsset = asset("m4").copy(isLiveOrMotionPhoto = true)
        controller.loadAssets(listOf(motionAsset), onLoaded = {})
        controller.exportStaticPhoto()
        assertEquals(1, repo.exportStaticCalls)
        assertTrue(controller.state.isProcessing)

        // 导出已进入提交阶段（模拟 PhotoKit/MediaStore 已落库），此时页面销毁导致 scope 取消
        cancelActiveChildren(scope)
        exportGate.complete(Unit)

        // 结果不能被取消吞掉：状态与提示必须落到「已导出」，避免用户重试产生重复副本
        assertFalse(controller.state.isProcessing)
        assertTrue(controller.state.statusMessage?.contains("已导出为新的静态照片") == true)
        assertEquals(listOf("已导出为新的静态照片"), toasts)
    }

    @Test
    fun discardEditorAndHomeDropsTransientRestoreNoticeButKeepsHistory() {
        val repo = FakeExifRepository()
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        val batch = controller.state.historyBatches.first()
        repo.nextRestoreResult = { a -> SaveResult(assetId = a.id, success = false, errorMessage = "写回被拒绝") }
        controller.restoreBatch(batch)
        assertTrue(controller.state.historyNotice?.contains("写回被拒绝") == true)

        controller.discardEditorAndHome(onNavigateHome = {})

        // 撤销结果属于一次性提示，退出编辑页后不应残留到下次历史页
        assertNull(controller.state.historyNotice)
        assertEquals(1, controller.state.historyBatches.size)
    }

    @Test
    fun discardEditorAndHomeKeepsPersistentHistoryNotice() {
        val store = ScriptedHistoryStore(failSaves = true)
        val repo = FakeExifRepository()
        val controller = newController(repo, historyStore = store)
        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        controller.applyArtist("Alice")
        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)
        assertTrue(controller.state.historyNotice != null)

        controller.discardEditorAndHome(onNavigateHome = {})

        // 落盘失败是持久性告警，离开编辑页后仍要让用户看到
        assertTrue(controller.state.historyNotice != null)
    }
}
