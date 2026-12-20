package com.fmyron.exifbox.ui.workbench

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.BatchTimeMode
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.i18n.AppLanguage
import com.fmyron.exifbox.i18n.AppStringsProvider
import com.fmyron.exifbox.platform.isAndroidPlatform
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkbenchStateTest {
    @BeforeTest
    fun setChineseLocaleForLegacyAssertions() {
        AppStringsProvider.languageOverride = AppLanguage.ZH
    }

    @AfterTest
    fun resetLocaleOverride() {
        AppStringsProvider.languageOverride = null
    }


    @Test
    fun isTimeOrLocationOnlyDetectsFastPathAccurately() {
        assertTrue(MetadataPatch(newDateTimeOriginal = "2025:06:01 10:00:00").isTimeOrLocationOnly())
        assertTrue(MetadataPatch(clearLocation = true).isTimeOrLocationOnly())
        assertTrue(MetadataPatch(newLatitudeWgs84 = 31.23, newLongitudeWgs84 = 121.47).isTimeOrLocationOnly())

        assertFalse(
            MetadataPatch(
                newDateTimeOriginal = "2025:06:01 10:00:00",
                privacyOptions = setOf(PrivacyCleanOption.LOCATION),
            ).isTimeOrLocationOnly(),
        )
        assertFalse(MetadataPatch(rawTagOverrides = mapOf("UserComment" to "test")).isTimeOrLocationOnly())
        assertFalse(MetadataPatch(rawTagRemovals = listOf("Make")).isTimeOrLocationOnly())
    }

    @Test
    fun multiSelectionDiffAndReadOnlyDegradationWorkAsExpected() {
        val bundleA = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2024:05:01 10:00:00",
                latitudeWgs84 = 39.9,
                longitudeWgs84 = 116.4,
                model = "Xiaomi 14 Ultra",
            ),
            rawTags = emptyList(),
        )
        val bundleB = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "2",
                uriOrPath = "content://com.whatsapp.provider/2",
                fileName = "IMG_2.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = false,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2024:05:02 12:00:00",
                latitudeWgs84 = 31.2,
                longitudeWgs84 = 121.4,
                model = "iPhone 16 Pro",
            ),
            rawTags = emptyList(),
        )

        val state = WorkbenchUiState(selectedBundles = listOf(bundleA, bundleB))
        assertTrue(state.isBatchMode)
        assertFalse(state.canModifyAllOriginals)
        assertEquals("已选择 2 张照片", state.summaryTitle())
        assertEquals("多个值", state.displayDateTime())
        assertEquals("多个位置", state.displayLocation())
        assertEquals("多个机型（点击查看单张原始数据）", state.displayCameraSummary())
    }

    @Test
    fun batchTimePlanIsDisplayedAndGatedForIOSInPlaceEdit() {
        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(dateTimeOriginal = "2024:05:01 10:00:00"),
            rawTags = emptyList(),
        )
        val state = WorkbenchUiState(
            selectedBundles = listOf(bundle),
            batchTimePlan = BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 3600),
        )

        assertEquals("相对偏移：+01:00:00", state.displayDateTime())
        assertTrue(state.hasPendingChanges)
        assertTrue(state.canModifyOriginalForEdit(platformSupportsExifInPlace = false))
        assertTrue(state.canModifyOriginalForEdit(platformSupportsExifInPlace = true))

        val privacyState = state.copy(
            pendingPatch = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.ALL_METADATA)),
        )
        assertFalse(privacyState.canModifyOriginalForEdit(platformSupportsExifInPlace = false))
        assertTrue(privacyState.canModifyOriginalForEdit(platformSupportsExifInPlace = true))
    }

    @Test
    fun syncToggleAloneDoesNotLightUpSave() {
        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(dateTimeOriginal = "2024:05:01 10:00:00"),
            rawTags = emptyList(),
        )
        val toggleOnly = WorkbenchUiState(
            selectedBundles = listOf(bundle),
            pendingPatch = MetadataPatch(syncAllTimeFields = false),
        )
        assertFalse(toggleOnly.hasPendingChanges)

        assertTrue(
            toggleOnly.copy(
                batchTimePlan = BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 60),
            ).hasPendingChanges,
        )
    }

    @Test
    fun hasWritableChangesIgnoresSyncFlagAndDetectsRealEdits() {
        assertFalse(MetadataPatch().hasWritableChanges())
        assertFalse(MetadataPatch(syncAllTimeFields = false).hasWritableChanges())
        assertTrue(MetadataPatch(newDateTimeOriginal = "2024:05:01 10:00:00").hasWritableChanges())
        assertTrue(MetadataPatch(newArtist = "张三").hasWritableChanges())
        assertTrue(MetadataPatch(clearLocation = true).hasWritableChanges())
        assertTrue(MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.LOCATION)).hasWritableChanges())
        assertTrue(MetadataPatch(rawTagOverrides = mapOf("Make" to "X")).hasWritableChanges())
    }

    @Test
    fun inPlaceDisableReasonCoversSourceFormatAndMotionPhoto() {
        fun bundle(id: String, canModifyOriginal: Boolean, isMotionPhoto: Boolean = false) =
            PhotoMetadataBundle(
                asset = PhotoAssetRef(
                    id = id,
                    uriOrPath = "content://media/external/images/media/$id",
                    fileName = "IMG_$id.jpg",
                    mimeType = "image/jpeg",
                    canModifyOriginal = canModifyOriginal,
                    isLiveOrMotionPhoto = isMotionPhoto,
                ),
                structured = StructuredMetadata(),
                rawTags = emptyList(),
            )

        val readOnly = WorkbenchUiState(selectedBundles = listOf(bundle("1", false)))
        assertFalse(readOnly.canModifyOriginalForEdit(platformSupportsExifInPlace = true))
        assertTrue(readOnly.inPlaceDisableReason(platformSupportsExifInPlace = true)!!.contains("只读"))

        val motionPhoto = WorkbenchUiState(
            selectedBundles = listOf(bundle("2", canModifyOriginal = true, isMotionPhoto = true)),
            pendingPatch = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.ALL_METADATA)),
        )
        assertFalse(motionPhoto.canModifyOriginalForEdit(platformSupportsExifInPlace = true))
        assertTrue(
            motionPhoto.inPlaceDisableReason(platformSupportsExifInPlace = true)!!.contains("动态照片"),
        )

        val iosExifEdit = WorkbenchUiState(
            selectedBundles = listOf(bundle("3", canModifyOriginal = true)),
            pendingPatch = MetadataPatch(rawTagOverrides = mapOf("Make" to "X")),
        )
        assertFalse(iosExifEdit.canModifyOriginalForEdit(platformSupportsExifInPlace = false))
        assertTrue(
            iosExifEdit.inPlaceDisableReason(platformSupportsExifInPlace = false)!!.contains("iOS"),
        )
    }

    @Test
    fun undoRedoRestoresPendingEdits() {
        val base = WorkbenchUiState()
        val first = base.applyEdit(
            base.copy(pendingPatch = base.pendingPatch.copy(clearLocation = true)),
        )
        assertTrue(first.canUndo)
        assertFalse(first.canRedo)

        val second = first.applyEdit(
            first.copy(pendingPatch = first.pendingPatch.copy(newDateTimeOriginal = "2025:01:01 10:00:00")),
        )
        assertTrue(second.pendingPatch.clearLocation)
        assertEquals("2025:01:01 10:00:00", second.pendingPatch.newDateTimeOriginal)

        val undone = second.undoEdit()
        assertTrue(undone.pendingPatch.clearLocation)
        assertEquals(null, undone.pendingPatch.newDateTimeOriginal)
        assertTrue(undone.canRedo)

        val redone = undone.redoEdit()
        assertTrue(redone.pendingPatch.clearLocation)
        assertEquals("2025:01:01 10:00:00", redone.pendingPatch.newDateTimeOriginal)
        assertFalse(redone.canRedo)
    }

    @Test
    fun newEditAfterUndoClearsRedoStack() {
        val base = WorkbenchUiState()
        val edited = base.applyEdit(
            base.copy(pendingPatch = base.pendingPatch.copy(clearLocation = true)),
        )
        val undone = edited.undoEdit()
        assertTrue(undone.canRedo)

        val replacement = undone.applyEdit(
            undone.copy(pendingPatch = undone.pendingPatch.copy(newDateTimeOriginal = "2024:02:02 08:00:00")),
        )
        assertFalse(replacement.canRedo)
        assertTrue(replacement.canUndo)
    }

    @Test
    fun noOpEditDoesNotPolluteUndoStack() {
        val base = WorkbenchUiState()
        val same = base.applyEdit(base.copy(statusMessage = "没有实际修改"))
        assertFalse(same.canUndo)
        assertFalse(same.canRedo)
    }

    @Test
    fun formatsReadableDateTimeShutterAndArtistSoftware() {
        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2026:05:01 12:30:00",
                createDate = "2026:05:01 12:30:01",
                modifyDate = "2026:05:02 09:00:00",
                offsetTimeOriginal = "+08:00",
                make = "Sony",
                model = "A7M4",
                fNumber = "1.80",
                exposureTime = "0.004",
                iso = 200,
                artist = "Alice",
                software = "Lightroom",
            ),
            rawTags = emptyList(),
        )
        val state = WorkbenchUiState(selectedBundles = listOf(bundle))

        assertEquals("2026-05-01 12:30:00", state.displayDateTime())
        val details = state.displayTimeDetails()!!
        assertTrue(details.contains("数字化时间：2026-05-01 12:30:01"))
        assertTrue(details.contains("修改时间：2026-05-02 09:00:00"))
        assertEquals("Sony A7M4 · f/1.8 · 1/250s · ISO 200", state.displayCameraSummary())
        assertEquals("Alice", state.displayArtist())
        assertEquals("Lightroom", state.displaySoftware())

        val edited = state.copy(
            pendingPatch = MetadataPatch(newArtist = "Bob", clearSoftware = true),
        )
        assertEquals("Bob (已修改)", edited.displayArtist())
        assertEquals("已标记清除", edited.displaySoftware())
        assertTrue(edited.hasPendingChanges)
        assertFalse(edited.pendingPatch.isTimeOrLocationOnly())
        assertFalse(edited.canModifyOriginalForEdit(platformSupportsExifInPlace = false))

        val multiPrivacy = state.copy(
            pendingPatch = MetadataPatch(
                privacyOptions = setOf(PrivacyCleanOption.LOCATION, PrivacyCleanOption.DEVICE),
            ),
        )
        assertTrue(multiPrivacy.hasPrivacyPending)
        assertTrue(multiPrivacy.pendingPatch.clearsLocationMetadata())
        assertTrue(multiPrivacy.pendingPatch.clearsDeviceMetadata())
        assertFalse(multiPrivacy.pendingPatch.clearsTimeMetadata())
        assertFalse(multiPrivacy.pendingPatch.clearsAllMetadata())

        val southWest = state.copy(
            pendingPatch = MetadataPatch(newLatitudeWgs84 = -33.8688, newLongitudeWgs84 = -151.2093),
        )
        assertEquals("33.8688° S, 151.2093° W (已修改)", southWest.displayLocation())
    }

    @Test
    fun displaysMergedCameraParamsHeaderSpecsAndRenamePreview() {
        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "DSC0001.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2026:12:05 10:12:45",
                make = "Nikon",
                model = "Z8",
                lensModel = "NIKKOR Z 24-70mm f/2.8 S",
                focalLength = "35mm",
                fNumber = "2.8",
                exposureTime = "0.01",
                iso = 100,
                exposureBias = "+0.3 EV",
                whiteBalance = "自动白平衡",
                flash = "未闪光",
                width = 4000,
                height = 3000,
                fileSizeBytes = 2L * 1024L * 1024L,
            ),
            rawTags = emptyList(),
        )
        val state = WorkbenchUiState(selectedBundles = listOf(bundle))

        assertEquals(
            "Nikon Z8 · 35mm · f/2.8 · 1/100s · ISO 100 · +0.3 EV · 自动白平衡 · 未闪光",
            state.displayCameraSummary(),
        )
        assertEquals("镜头：NIKKOR Z 24-70mm f/2.8 S", state.displayCameraDetails())
        assertEquals("4000×3000 · 2.0 MB · JPEG", state.displayHeaderSpecs())
        assertEquals("IMG_20261205_101245.jpg", state.displayRenameFileName())

        val renameOnly = MetadataPatch(renameToShootingTime = true)
        assertFalse(renameOnly.hasMetadataEdits())
        assertTrue(renameOnly.hasWritableChanges())
        assertFalse(renameOnly.isTimeOrLocationOnly())
    }

    @Test
    fun frozenRetryTargetsKeepSaveEnabledAndShowPendingPreview() {
        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(dateTimeOriginal = "2026:01:01 12:00:00"),
            rawTags = emptyList(),
        )
        val state = WorkbenchUiState(
            selectedBundles = listOf(bundle),
            batchTimeRetryTargets = mapOf("1" to "2026:01:01 12:00:30"),
        )
        // 部分失败/取消后回来：只剩冻结时间、没有其他补丁，也必须让保存可用，否则重试入口不可达
        assertTrue(state.hasPendingChanges)
        assertEquals("2026-01-01 12:00:30 (已修改)", state.displayDateTime())
        // 冻结时间属于时间类编辑：iOS 原地改时间的快速路径不能被误降级成「另存为新图」
        assertTrue(state.canModifyOriginalForEdit(platformSupportsExifInPlace = false))

        val batch = state.copy(
            selectedBundles = listOf(bundle, bundle.copy(asset = bundle.asset.copy(id = "2"))),
        )
        assertEquals("待重试时间（1 张）", batch.displayDateTime())
    }

    @Test
    fun displayDateTimePrefersRepositoryDisplayValueOverFileExif() {
        // 仓储层把「相册时间」算进 displayDateTimeOriginal；文件 EXIF 原值保持不变，
        // 展示优先用派生值，写入/撤销仍读 dateTimeOriginal（这里只锁展示优先级）
        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/external/images/media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2026:05:01 10:00:00",
                displayDateTimeOriginal = "2026:05:01 18:00:00",
            ),
            rawTags = emptyList(),
        )
        val state = WorkbenchUiState(selectedBundles = listOf(bundle))
        assertEquals("2026-05-01 18:00:00", state.displayDateTime())
        assertEquals("2026:05:01 10:00:00", state.selectedBundles.single().structured.dateTimeOriginal)

        // 没有派生值（Android 读路径）时回退到文件 EXIF
        val androidLike = state.copy(
            selectedBundles = listOf(
                bundle.copy(structured = bundle.structured.copy(displayDateTimeOriginal = null)),
            ),
        )
        assertEquals("2026-05-01 10:00:00", androidLike.displayDateTime())
    }

    @Test
    fun canExportStaticPhotoExcludesRawAndAndroidUnsupportedHeic() {
        fun state(fileName: String, mimeType: String, motion: Boolean = true) = WorkbenchUiState(
            selectedBundles = listOf(
                PhotoMetadataBundle(
                    asset = PhotoAssetRef(
                        id = "1",
                        uriOrPath = "content://media/external/images/media/1",
                        fileName = fileName,
                        mimeType = mimeType,
                        canModifyOriginal = true,
                        isLiveOrMotionPhoto = motion,
                    ),
                    structured = StructuredMetadata(),
                    rawTags = emptyList(),
                ),
            ),
        )

        assertTrue(state("IMG_1.jpg", "image/jpeg").canExportStaticPhoto)
        assertFalse(state("IMG_1.jpg", "image/jpeg", motion = false).canExportStaticPhoto)
        // RAW 在任何平台都不能无损导出静态图
        assertFalse(state("IMG_1.dng", "image/x-adobe-dng").canExportStaticPhoto)
        // HEIC 动态照片：Android 仓储不支持写 HEIC，入口必须收起；iOS 的 HEIC Live Photo 仍可导出
        assertEquals(!isAndroidPlatform, state("IMG_1.heic", "image/heic").canExportStaticPhoto)
    }
}
