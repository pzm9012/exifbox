package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.i18n.AppLanguage
import com.fmyron.exifbox.i18n.AppStringsProvider
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BatchTimePlannerTest {
    @BeforeTest
    fun setChineseLocaleForLegacyAssertions() {
        AppStringsProvider.languageOverride = AppLanguage.ZH
    }

    @AfterTest
    fun resetLocaleOverride() {
        AppStringsProvider.languageOverride = null
    }


    private fun bundle(id: String, fileName: String, dateTime: String? = null): PhotoMetadataBundle {
        return PhotoMetadataBundle(
            asset = PhotoAssetRef(
                id = id,
                uriOrPath = "content://media/external/images/media/$id",
                fileName = fileName,
                mimeType = "image/jpeg",
                canModifyOriginal = true,
            ),
            structured = StructuredMetadata(dateTimeOriginal = dateTime),
            rawTags = emptyList(),
        )
    }

    @Test
    fun uniformPlanAppliesBaseTimeToEveryPhoto() {
        val bundles = listOf(
            bundle("1", "IMG_1.jpg", "2020:01:01 00:00:00"),
            bundle("2", "IMG_2.jpg"),
        )
        val result = BatchTimePlanner.compute(
            BatchTimePlan(mode = BatchTimeMode.UNIFORM, baseDateTime = "2024:05:01 10:00:00"),
            bundles,
        )

        assertEquals("2024:05:01 10:00:00", result.dateTimes["1"])
        assertEquals("2024:05:01 10:00:00", result.dateTimes["2"])
        assertEquals(0, result.skippedCount)
    }

    @Test
    fun offsetPlanShiftsEachPhotoAndSkipsMissingOriginalTime() {
        val bundles = listOf(
            bundle("a", "a.jpg", "2024:02:29 23:59:59"),
            bundle("b", "b.jpg"),
            bundle("c", "c.jpg", "2023:12:31 23:59:59"),
        )
        val result = BatchTimePlanner.compute(
            BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 1),
            bundles,
        )

        assertEquals("2024:03:01 00:00:00", result.dateTimes["a"])
        assertEquals("2024:01:01 00:00:00", result.dateTimes["c"])
        assertEquals(listOf("b"), result.skippedAssetIds)
    }

    @Test
    fun sequentialPlanIncrementsInSelectionOrder() {
        val bundles = listOf(
            bundle("1", "IMG_1.jpg"),
            bundle("2", "IMG_2.jpg"),
            bundle("3", "IMG_3.jpg"),
        )
        val result = BatchTimePlanner.compute(
            BatchTimePlan(
                mode = BatchTimeMode.SEQUENTIAL,
                baseDateTime = "2024:05:01 10:00:00",
                stepSeconds = 2,
            ),
            bundles,
        )

        assertEquals("2024:05:01 10:00:00", result.dateTimes["1"])
        assertEquals("2024:05:01 10:00:02", result.dateTimes["2"])
        assertEquals("2024:05:01 10:00:04", result.dateTimes["3"])
    }

    @Test
    fun filenamePlanHandlesStandardAndWechatNamesAndSkipsUnmatched() {
        val bundles = listOf(
            bundle("std", "IMG_20230501_143022.jpg"),
            bundle("wechat", "mmexport1682922622000.jpg"),
            bundle("none", "vacation_cover.jpg"),
        )
        val result = BatchTimePlanner.compute(
            BatchTimePlan(mode = BatchTimeMode.FROM_FILENAME, filenameOffsetMinutes = 8 * 60),
            bundles,
        )

        assertEquals("2023:05:01 14:30:22", result.dateTimes["std"])
        assertEquals("2023:05:01 14:30:22", result.dateTimes["wechat"])
        assertEquals(listOf("none"), result.skippedAssetIds)
        assertEquals(2, result.appliedCount)
    }

    @Test
    fun invalidBaseDateTimeSkipsAllPhotos() {
        val bundles = listOf(bundle("1", "a.jpg"), bundle("2", "b.jpg"))
        val result = BatchTimePlanner.compute(
            BatchTimePlan(mode = BatchTimeMode.UNIFORM, baseDateTime = "2023:02:29 00:00:00"),
            bundles,
        )

        assertTrue(result.dateTimes.isEmpty())
        assertEquals(2, result.skippedCount)
    }

    @Test
    fun emptySelectionProducesEmptyResult() {
        val result = BatchTimePlanner.compute(
            BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 60),
            emptyList(),
        )

        assertTrue(result.dateTimes.isEmpty())
        assertEquals(0, result.skippedCount)
    }

    @Test
    fun offsetLabelIsHumanReadable() {
        assertEquals("+01:00:00", BatchTimePlanner.formatOffsetSeconds(3600))
        assertEquals("-00:01:30", BatchTimePlanner.formatOffsetSeconds(-90))
        assertEquals("+00:00:00", BatchTimePlanner.formatOffsetSeconds(0))
        assertEquals("+1天 01:01:01", BatchTimePlanner.formatOffsetSeconds(86400 + 3661))
    }

    @Test
    fun mergeIntoKeepsUserSyncFlagAndOtherEdits() {
        val base = MetadataPatch(
            syncAllTimeFields = false,
            clearLocation = true,
            rawTagOverrides = mapOf("Make" to "X"),
        )
        val merged = BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 60)
            .mergeInto(base, "2024:05:01 10:00:01")

        assertEquals("2024:05:01 10:00:01", merged.newDateTimeOriginal)
        assertFalse(merged.syncAllTimeFields)
        assertTrue(merged.clearLocation)
        assertEquals("X", merged.rawTagOverrides["Make"])
    }

    @Test
    fun mergeIntoWithoutPlannedTimeKeepsOtherEdits() {
        val base = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.LOCATION))
        val merged = BatchTimePlan(mode = BatchTimeMode.FROM_FILENAME).mergeInto(base, null)

        assertNull(merged.newDateTimeOriginal)
        assertEquals(setOf(PrivacyCleanOption.LOCATION), merged.privacyOptions)
    }

    @Test
    fun initialModeRestoresAppliedPlanForSingleAndBatch() {
        assertEquals(
            BatchTimeMode.OFFSET,
            BatchTimePlanner.initialModeFor(BatchTimePlan(mode = BatchTimeMode.OFFSET), isBatchMode = false),
        )
        assertEquals(
            BatchTimeMode.FROM_FILENAME,
            BatchTimePlanner.initialModeFor(BatchTimePlan(mode = BatchTimeMode.FROM_FILENAME), isBatchMode = false),
        )
        // 单张照片不支持按序递增，回落到统一设置
        assertEquals(
            BatchTimeMode.UNIFORM,
            BatchTimePlanner.initialModeFor(BatchTimePlan(mode = BatchTimeMode.SEQUENTIAL), isBatchMode = false),
        )
        assertEquals(
            BatchTimeMode.SEQUENTIAL,
            BatchTimePlanner.initialModeFor(BatchTimePlan(mode = BatchTimeMode.SEQUENTIAL), isBatchMode = true),
        )
        assertEquals(BatchTimeMode.UNIFORM, BatchTimePlanner.initialModeFor(null, isBatchMode = false))
    }

    @Test
    fun sequentialRetryFreezesTargetTimesToAvoidCollisions() {
        val bundles = listOf(
            bundle("A", "A.jpg"),
            bundle("B", "B.jpg"),
            bundle("C", "C.jpg"),
        )
        val plan = BatchTimePlan(
            mode = BatchTimeMode.SEQUENTIAL,
            baseDateTime = "2024:05:01 12:00:00",
            stepSeconds = 1,
        )
        val result = BatchTimePlanner.compute(plan, bundles)
        assertEquals("2024:05:01 12:00:01", result.dateTimes["B"])
        assertEquals("2024:05:01 12:00:02", result.dateTimes["C"])

        val retry = BatchTimePlanner.retryTargetsFor(plan, result, listOf("B", "C"))
        assertEquals("2024:05:01 12:00:01", retry["B"])
        assertEquals("2024:05:01 12:00:02", retry["C"])

        // 若重试时对剩余照片重新编号，B 会退回 12:00:00，与已成功的 A 撞时间
        val naiveRetry = BatchTimePlanner.compute(plan, bundles.drop(1))
        assertEquals("2024:05:01 12:00:00", naiveRetry.dateTimes["B"])

        // 非按序模式无需冻结
        assertTrue(
            BatchTimePlanner.retryTargetsFor(
                BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 60),
                result,
                listOf("B"),
            ).isEmpty(),
        )
    }

    @Test
    fun previewLabelDescribesPlan() {
        assertEquals(
            "相对偏移：-00:30:00",
            BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = -1800).previewLabel(),
        )
        assertEquals(
            "按序递增：基准 2024:01:01 00:00:00，每张 +1 秒",
            BatchTimePlan(
                mode = BatchTimeMode.SEQUENTIAL,
                baseDateTime = "2024:01:01 00:00:00",
                stepSeconds = 1,
            ).previewLabel(),
        )
    }
}
