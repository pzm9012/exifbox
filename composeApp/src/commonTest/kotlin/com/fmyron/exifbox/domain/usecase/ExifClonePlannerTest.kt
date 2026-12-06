package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.RawMetadataTag
import com.fmyron.exifbox.domain.StructuredMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExifClonePlannerTest {

    private fun sampleBundle(): PhotoMetadataBundle = PhotoMetadataBundle(
        asset = PhotoAssetRef(
            id = "src-1",
            uriOrPath = "content://media/external/images/media/1",
            fileName = "IMG_001.jpg",
            mimeType = "image/jpeg",
            canModifyOriginal = true,
            displayPath = "/storage/emulated/0/DCIM/Camera/IMG_001.jpg",
        ),
        structured = StructuredMetadata(
            dateTimeOriginal = "2026:05:01 12:30:00",
            latitudeWgs84 = 39.9042,
            longitudeWgs84 = 116.4074,
            make = "Xiaomi",
            model = "15 Ultra",
            artist = "张三",
            software = "ExifBox",
        ),
        rawTags = listOf(
            RawMetadataTag("EXIF", "DateTimeOriginal", "2026:05:01 12:30:00", "2026:05:01 12:30:00", true),
            RawMetadataTag("TIFF", "Make", "Xiaomi", "Xiaomi", true),
            RawMetadataTag("TIFF", "Model", "15 Ultra", "15 Ultra", true),
            RawMetadataTag("TIFF", "Artist", "张三", "张三", true),
            RawMetadataTag("TIFF", "Software", "ExifBox", "ExifBox", true),
            RawMetadataTag("TIFF", "Orientation", "1", "1", true),
            RawMetadataTag("EXIF", "ColorSpace", "1", "1", true),
            RawMetadataTag("EXIF", "OffsetTimeOriginal", "+08:00", "+08:00", true),
            RawMetadataTag("EXIF", "OffsetTimeDigitized", "+08:00", "+08:00", true),
            RawMetadataTag("EXIF", "OffsetTime", "+08:00", "+08:00", true),
            RawMetadataTag("EXIF", "ImageUniqueID", "0123456789abcdef", "0123456789abcdef", true),
            RawMetadataTag("GPS", "GPSLatitude", "39/1,54/1,1512/100", "39/1,54/1,1512/100", true),
            RawMetadataTag("XMP", "Xmp", "<xmp/>", "<xmp/>", true),
            RawMetadataTag("File/Asset", "FileName", "IMG_001.jpg", "IMG_001.jpg", false),
            RawMetadataTag("EXIF", "UserComment", "abc", "abc", false),
        ),
    )

    @Test
    fun extractCloneableItemsMergesGpsAndFiltersProtectedAndNonWritableTags() {
        val items = ExifClonePlanner.extractCloneableItems(sampleBundle())
        val ids = items.map { it.id }

        assertEquals(
            listOf(
                ExifClonePlanner.LOCATION_ITEM_ID,
                "DateTimeOriginal",
                "Make",
                "Model",
                "Artist",
                "Software",
            ),
            ids,
        )
        assertTrue(items.first().isLocation)
        assertTrue(items.first().displayValue.contains("N") && items.first().displayValue.contains("E"))
        assertFalse("Orientation" in ids)
        assertFalse("ColorSpace" in ids)
        assertFalse("OffsetTimeOriginal" in ids)
        assertFalse("OffsetTimeDigitized" in ids)
        assertFalse("OffsetTime" in ids)
        // 唯一影像 ID 是「身份」不是可复用参数：克隆过去等于伪造来源
        assertFalse("ImageUniqueID" in ids)
        assertFalse("GPSLatitude" in ids)
        assertFalse("Xmp" in ids)
        assertFalse("FileName" in ids)
        assertFalse("UserComment" in ids)
    }

    @Test
    fun buildPatchOnlyIncludesSelectedItemsAndDisablesSyncAllTimes() {
        val bundle = sampleBundle()
        val items = ExifClonePlanner.extractCloneableItems(bundle)

        val partialPatch = ExifClonePlanner.buildPatch(
            source = bundle,
            items = items,
            selectedIds = setOf(ExifClonePlanner.LOCATION_ITEM_ID, "DateTimeOriginal", "Make"),
        )
        assertEquals("2026:05:01 12:30:00", partialPatch.newDateTimeOriginal)
        assertFalse(partialPatch.syncAllTimeFields)
        assertEquals(39.9042, partialPatch.newLatitudeWgs84)
        assertEquals(116.4074, partialPatch.newLongitudeWgs84)
        assertNull(partialPatch.newArtist)
        assertNull(partialPatch.newSoftware)
        assertEquals(mapOf("Make" to "Xiaomi"), partialPatch.rawTagOverrides)

        val emptyPatch = ExifClonePlanner.buildPatch(bundle, items, emptySet())
        assertFalse(emptyPatch.hasWritableChanges())
    }

    @Test
    fun isSamePhotoMatchesByIdUriOrDisplayPath() {
        val src = sampleBundle().asset
        val sameByPath = PhotoAssetRef(
            id = "saf-99",
            uriOrPath = "content://com.android.externalstorage.documents/document/primary:DCIM/Camera/IMG_001.jpg",
            fileName = "IMG_001.jpg",
            mimeType = "image/jpeg",
            canModifyOriginal = true,
            displayPath = "/storage/emulated/0/DCIM/Camera/IMG_001.jpg",
        )
        val different = PhotoAssetRef(
            id = "src-2",
            uriOrPath = "content://media/external/images/media/2",
            fileName = "IMG_002.jpg",
            mimeType = "image/jpeg",
            canModifyOriginal = true,
            displayPath = "/storage/emulated/0/DCIM/Camera/IMG_002.jpg",
        )
        assertTrue(ExifClonePlanner.isSamePhoto(src, src))
        assertTrue(ExifClonePlanner.isSamePhoto(src, sameByPath))
        assertFalse(ExifClonePlanner.isSamePhoto(src, different))
    }

    @Test
    fun handlesIosPrefixedTagKeysForFilteringLabelsAndTimeOnlyPatch() {
        val iosBundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "ios-1",
                uriOrPath = "ph://1",
                fileName = "IMG_IOS.heic",
                mimeType = "image/heic",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2026:05:01 12:30:00",
                latitudeWgs84 = 35.6762,
                longitudeWgs84 = 139.6503,
            ),
            rawTags = listOf(
                RawMetadataTag("EXIF", "exif:DateTimeOriginal", "2026:05:01 12:30:00", "2026:05:01 12:30:00", true),
                RawMetadataTag("EXIF", "exif:OffsetTimeOriginal", "+09:00", "+09:00", true),
                RawMetadataTag("EXIF", "exif:ColorSpace", "1", "1", true),
                RawMetadataTag("TIFF", "tiff:Orientation", "1", "1", true),
                RawMetadataTag("TIFF", "tiff:Artist", "Taro", "Taro", true),
                RawMetadataTag("GPS", "gps:Latitude", "35.6762", "35.6762", true),
            ),
        )
        val items = ExifClonePlanner.extractCloneableItems(iosBundle)
        assertEquals(
            listOf(ExifClonePlanner.LOCATION_ITEM_ID, "exif:DateTimeOriginal", "tiff:Artist"),
            items.map { it.id },
        )

        val timeOnlyPatch = ExifClonePlanner.buildPatch(
            source = iosBundle,
            items = items,
            selectedIds = setOf(ExifClonePlanner.LOCATION_ITEM_ID, "exif:DateTimeOriginal"),
        )
        assertTrue(timeOnlyPatch.isTimeOrLocationOnly())
        assertEquals("2026:05:01 12:30:00", timeOnlyPatch.newDateTimeOriginal)
    }

    @Test
    fun extractsCloneableItemsFromReadOnlyHeicOrRawSource() {
        val heicBundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "heic-1",
                uriOrPath = "content://media/external/images/media/99",
                fileName = "IMG_001.heic",
                mimeType = "image/heic",
                canModifyOriginal = false,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2026:05:01 12:30:00",
                make = "Apple",
                model = "iPhone 16 Pro",
            ),
            rawTags = listOf(
                RawMetadataTag("EXIF", "DateTimeOriginal", "2026:05:01 12:30:00", "2026:05:01 12:30:00", false),
                RawMetadataTag("TIFF", "Make", "Apple", "Apple", false),
                RawMetadataTag("TIFF", "Model", "iPhone 16 Pro", "iPhone 16 Pro", false),
                RawMetadataTag("TIFF", "Orientation", "1", "1", false),
                RawMetadataTag("EXIF", "OffsetTimeOriginal", "+08:00", "+08:00", false),
            ),
        )
        val ids = ExifClonePlanner.extractCloneableItems(heicBundle).map { it.id }
        assertEquals(listOf("DateTimeOriginal", "Make", "Model"), ids)
    }
}
