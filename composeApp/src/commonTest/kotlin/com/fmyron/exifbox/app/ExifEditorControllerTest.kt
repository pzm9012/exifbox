package com.fmyron.exifbox.app

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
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

        var pendingReadGate: CompletableDeferred<Unit>? = null
        var nextReadAction: ((PhotoAssetRef) -> Unit)? = null
        var pendingApplyGate: CompletableDeferred<Unit>? = null
        var grantWritePermission: Boolean = true
        var nextApplyResult: ((PhotoAssetRef, MetadataPatch, SaveMode) -> SaveResult)? = null
        val lastAppliedModes = mutableListOf<SaveMode>()
        val requestedPermissionModes = mutableListOf<SaveMode>()
        val lastRestoreScopes = mutableMapOf<String, Set<RestoreScope>?>()
    val lastRestoreTags = mutableMapOf<String, Set<String>?>()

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

        override suspend fun requestWritePermission(assets: List<PhotoAssetRef>, mode: SaveMode): Boolean {
            writePermissionCalls += 1
            requestedPermissionModes += mode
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

    @Test
    fun cloneExifSelectsTargetFromGalleryAndAppliesPatchWithSaveSheet() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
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
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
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
        assertEquals(0, repo.writePermissionCalls)
        assertEquals(listOf(SaveMode.SAVE_AS_NEW), repo.lastAppliedModes)
        assertEquals(listOf("克隆成功"), toasts)
    }

    @Test
    fun cloneExifRejectsOrFiltersTargetSameAsSourcePhoto() {
        val repo = FakeExifRepository()
        val toasts = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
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
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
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
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = iosRepo,
            scope = scope,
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
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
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
    fun loadAssetsResetsProcessingFlagOnCancellation() {
        val repo = FakeExifRepository()
        repo.nextReadAction = { throw CancellationException("cancelled") }
        val controller = newController(repo)

        controller.loadAssets(listOf(asset("1")), onLoaded = {})
        assertFalse(controller.state.isProcessing)
    }

    @Test
    fun cloneExifSkipsTargetWhenPreWriteSnapshotReadFails() {
        val repo = FakeExifRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = ExifEditorController(
            repository = repo,
            scope = scope,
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
        val controller = newController(repo)
        controller.loadAssets(listOf(asset("1"), asset("2"), asset("3")), onLoaded = {})
        controller.applyArtist("Alice")
        repo.nextApplyResult = { a, _, _ ->
            if (a.id == "2") throw CancellationException("cancelled")
            SaveResult(assetId = a.id, success = true)
        }

        controller.confirmSave(SaveMode.MODIFY_ORIGINAL)

        // 第 1 张已写入必须进历史；2、3 留在选区，重试不会把 1 再写一遍
        assertEquals(1, controller.state.historyBatches.size)
        assertEquals(listOf("1"), controller.state.historyBatches.first().snapshots.map { it.asset.id })
        assertEquals(listOf("2", "3"), controller.state.selectedBundles.map { it.asset.id })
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
        // 原始标签只回写定位组，不能把快照里其它可写标签（如 Artist）一起写回去
        assertEquals(ExifTagCatalog.GPS_TAG_NAMES, repo.lastRestoreTags["1"])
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
        assertEquals(ExifTagCatalog.TIME_TAG_NAMES, tags)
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
}
