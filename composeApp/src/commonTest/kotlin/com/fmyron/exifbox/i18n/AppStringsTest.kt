package com.fmyron.exifbox.i18n

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.RawMetadataTag
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.BatchTimeMode
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.ExifClonePlanner
import com.fmyron.exifbox.domain.usecase.GalleryPaging
import com.fmyron.exifbox.ui.workbench.WorkbenchUiState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppStringsTest {

    @AfterTest
    fun resetLanguageOverride() {
        AppStringsProvider.languageOverride = null
    }

    @Test
    fun resolvesChineseForAllZhTagsAndEnglishForNonChineseTags() {
        assertEquals(AppLanguage.ZH, resolveAppLanguage("zh"))
        assertEquals(AppLanguage.ZH, resolveAppLanguage("zh-CN"))
        assertEquals(AppLanguage.ZH, resolveAppLanguage("zh-Hans-CN"))
        assertEquals(AppLanguage.ZH, resolveAppLanguage("zh-Hant-TW"))
        assertEquals(AppLanguage.ZH, resolveAppLanguage("ZH_HK"))

        assertEquals(AppLanguage.EN, resolveAppLanguage("en"))
        assertEquals(AppLanguage.EN, resolveAppLanguage("en-US"))
        assertEquals(AppLanguage.EN, resolveAppLanguage("ja-JP"))
        assertEquals(AppLanguage.EN, resolveAppLanguage("ko-KR"))
        assertEquals(AppLanguage.EN, resolveAppLanguage("fr-FR"))
        assertEquals(AppLanguage.EN, resolveAppLanguage(""))
    }

    @Test
    fun switchesDomainAndWorkbenchStringsToEnglishWhenNonChinese() {
        AppStringsProvider.languageOverride = AppLanguage.EN

        assertEquals("All Photos", GalleryPaging.ALL_FOLDERS_NAME)
        assertEquals("+1d 01:01:01", BatchTimePlanner.formatOffsetSeconds(86400 + 3661))
        assertEquals(
            "Offset: -00:30:00",
            BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = -1800).previewLabel(),
        )

        val bundle = PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = "1",
                uriOrPath = "content://media/1",
                fileName = "IMG_1.jpg",
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(
                dateTimeOriginal = "2026:05:01 12:00:00",
                latitudeWgs84 = 39.9042,
                longitudeWgs84 = 116.4074,
            ),
            rawTags = listOf(
                RawMetadataTag("EXIF", "DateTimeOriginal", "2026:05:01 12:00:00", "2026:05:01 12:00:00", true),
            ),
        )
        val cloneItems = ExifClonePlanner.extractCloneableItems(bundle)
        assertEquals("Location (Lat/Lon only)", cloneItems.first().label)
        assertTrue(cloneItems[1].label.startsWith("Date Taken"))

        val state = WorkbenchUiState(
            selectedBundles = listOf(bundle, bundle.copy(asset = bundle.asset.copy(id = "2"))),
            pendingPatch = MetadataPatch(newArtist = "Alice"),
        )
        assertEquals("2 photos selected", state.summaryTitle())
        assertEquals("Alice (Modified)", state.displayArtist())
    }
}
