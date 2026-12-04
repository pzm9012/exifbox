package com.app.exif.ui.workbench

import com.app.exif.domain.MetadataPatch
import com.app.exif.domain.PhotoAssetRef
import com.app.exif.domain.PhotoMetadataBundle
import com.app.exif.domain.PrivacyCleanPreset
import com.app.exif.domain.StructuredMetadata
import com.app.exif.domain.usecase.BatchTimeMode
import com.app.exif.domain.usecase.BatchTimePlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkbenchStateTest {

    @Test
    fun isTimeOrLocationOnlyDetectsFastPathAccurately() {
        assertTrue(MetadataPatch(newDateTimeOriginal = "2025:06:01 10:00:00").isTimeOrLocationOnly())
        assertTrue(MetadataPatch(clearLocation = true).isTimeOrLocationOnly())
        assertTrue(MetadataPatch(newLatitudeWgs84 = 31.23, newLongitudeWgs84 = 121.47).isTimeOrLocationOnly())

        assertFalse(
            MetadataPatch(
                newDateTimeOriginal = "2025:06:01 10:00:00",
                privacyPreset = PrivacyCleanPreset.LOCATION_ONLY,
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
            pendingPatch = MetadataPatch(privacyPreset = PrivacyCleanPreset.ALL_METADATA),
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
        assertTrue(MetadataPatch(newOffsetTime = "+08:00").hasWritableChanges())
        assertTrue(MetadataPatch(clearLocation = true).hasWritableChanges())
        assertTrue(MetadataPatch(privacyPreset = PrivacyCleanPreset.LOCATION_ONLY).hasWritableChanges())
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
            pendingPatch = MetadataPatch(privacyPreset = PrivacyCleanPreset.ALL_METADATA),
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
}
