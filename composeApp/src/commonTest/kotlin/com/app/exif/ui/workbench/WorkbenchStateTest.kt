package com.app.exif.ui.workbench

import com.app.exif.domain.MetadataPatch
import com.app.exif.domain.PhotoAssetRef
import com.app.exif.domain.PhotoMetadataBundle
import com.app.exif.domain.PrivacyCleanPreset
import com.app.exif.domain.StructuredMetadata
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
}
