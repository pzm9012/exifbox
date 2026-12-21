package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.StructuredMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SavePlannerTest {

    @Test
    fun cleanupMatchesMixedCaseTagNamesAndKeepsUnrelatedKeysIntact() {
        val patch = MetadataPatch(
            privacyOptions = setOf(PrivacyCleanOption.LOCATION, PrivacyCleanOption.DEVICE),
            rawTagOverrides = mapOf(
                "exif:gPsLatitude" to "31", "aRTist" to "Alice", "xMp" to "<metadata/>",
                "xmp:cReatorTool" to "Editor", "exif:DateTimeOriginal" to "2026:05:01 12:00:00",
            ),
        )
        val photos = listOf(bundle("1"), bundle("2"))
        val times = mapOf("1" to "2026:05:01 12:00:00", "2" to "2026:05:01 12:01:00")
        val plan = SavePlanner.buildPlan(photos, patch, null, null, times)
        assertEquals(2, plan.writes.size)
        for (write in plan.writes) {
            assertEquals(times[write.bundle.asset.id], write.patch.newDateTimeOriginal)
            assertEquals(mapOf("exif:DateTimeOriginal" to "2026:05:01 12:00:00"), write.patch.rawTagOverrides)
        }

        val cleanTimes = patch.copy(privacyOptions = patch.privacyOptions + PrivacyCleanOption.TIME)
        val timePlan = BatchTimePlan(mode = BatchTimeMode.SEQUENTIAL, baseDateTime = "2026:05:01 12:00:00")
        val cleaned = SavePlanner.buildPlan(
            photos, cleanTimes, timePlan, BatchTimePlanner.compute(timePlan, photos), times.filterKeys { it == "1" },
        )
        assertEquals(2, cleaned.writes.size)
        assertTrue(cleaned.writes.all { it.patch.newDateTimeOriginal == null && it.patch.rawTagOverrides.isEmpty() })
    }

    private fun bundle(
        id: String,
        fileName: String = "IMG_$id.jpg",
        dateTime: String? = null,
    ): PhotoMetadataBundle {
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
    fun unmatchedTimeKeepsOtherEdits() {
        val matched = bundle("1", fileName = "IMG_20230501_143022.jpg")
        val unmatched = bundle("2", fileName = "vacation.jpg")
        val plan = BatchTimePlan(mode = BatchTimeMode.FROM_FILENAME)
        val planResult = BatchTimePlanner.compute(plan, listOf(matched, unmatched))
        val basePatch = MetadataPatch(privacyOptions = setOf(PrivacyCleanOption.LOCATION))

        val savePlan = SavePlanner.buildPlan(
            selectedBundles = listOf(matched, unmatched),
            basePatch = basePatch,
            batchTimePlan = plan,
            planResult = planResult,
            retryTargets = emptyMap(),
        )

        // 时间匹配：计划时间 + 其他编辑
        val matchedWrite = savePlan.writes.first { it.bundle.asset.id == "1" }
        assertEquals("2023:05:01 14:30:22", matchedWrite.patch.newDateTimeOriginal)
        assertEquals(setOf(PrivacyCleanOption.LOCATION), matchedWrite.patch.privacyOptions)
        // 时间未匹配：定位/隐私等其他编辑仍然写入
        val unmatchedWrite = savePlan.writes.first { it.bundle.asset.id == "2" }
        assertEquals(null, unmatchedWrite.patch.newDateTimeOriginal)
        assertEquals(setOf(PrivacyCleanOption.LOCATION), unmatchedWrite.patch.privacyOptions)
        assertTrue(savePlan.skipped.isEmpty())
    }

    @Test
    fun bundlesWithoutAnyWritableChangesAreSkipped() {
        val unmatched = bundle("1", fileName = "vacation.jpg")
        val plan = BatchTimePlan(mode = BatchTimeMode.FROM_FILENAME)
        val planResult = BatchTimePlanner.compute(plan, listOf(unmatched))

        val savePlan = SavePlanner.buildPlan(
            selectedBundles = listOf(unmatched),
            basePatch = MetadataPatch(),
            batchTimePlan = plan,
            planResult = planResult,
            retryTargets = emptyMap(),
        )

        assertTrue(savePlan.writes.isEmpty())
        assertEquals(listOf("1"), savePlan.skipped.map { it.asset.id })
    }

    @Test
    fun privacyCleanupSuppressesConflictingEditsIncludingFrozenTimes() {
        val photo = bundle("1")
        val patch = MetadataPatch(
            renameToShootingTime = true,
            newLatitudeWgs84 = 30.0,
            newLongitudeWgs84 = 120.0,
            rawTagOverrides = mapOf(
                "exif:GPSAltitude" to "30",
                "xmp:CreateDate" to "2026-05-01",
                "Xmp" to "<metadata/>",
                "Artist" to "Alice",
            ),
            privacyOptions = setOf(PrivacyCleanOption.LOCATION, PrivacyCleanOption.TIME),
        )
        val cleaned = SavePlanner.buildPlan(
            listOf(photo), patch, null, null, mapOf("1" to "2026:05:01 12:00:00"),
        ).writes.single().patch

        assertEquals(null, cleaned.newDateTimeOriginal)
        assertEquals(null, cleaned.newLatitudeWgs84)
        assertEquals(null, cleaned.newLongitudeWgs84)
        assertTrue(!cleaned.renameToShootingTime)
        assertEquals(mapOf("Artist" to "Alice"), cleaned.rawTagOverrides)
        assertEquals(patch.privacyOptions, cleaned.privacyOptions)

        val fullCleanup = SavePlanner.buildPlan(
            listOf(photo), patch.copy(privacyOptions = setOf(PrivacyCleanOption.ALL_METADATA)),
            null, null, emptyMap(),
        ).writes.single().patch
        assertTrue(fullCleanup.rawTagOverrides.isEmpty())
    }

    @Test
    fun frozenRetryTargetsTakePrecedenceOverPlanResult() {
        val bundleA = bundle("A")
        val plan = BatchTimePlan(
            mode = BatchTimeMode.SEQUENTIAL,
            baseDateTime = "2024:05:01 12:00:00",
            stepSeconds = 1,
        )
        val planResult = BatchTimePlanner.compute(plan, listOf(bundleA))

        val savePlan = SavePlanner.buildPlan(
            selectedBundles = listOf(bundleA),
            basePatch = MetadataPatch(),
            batchTimePlan = plan,
            planResult = planResult,
            retryTargets = mapOf("A" to "2024:05:01 23:59:59"),
        )

        assertEquals("2024:05:01 23:59:59", savePlan.writes.single().patch.newDateTimeOriginal)
    }

    @Test
    fun retryTargetsFreezeOnlyForSequentialPlanAndPreserveExisting() {
        val planResult = BatchTimePlanResult(
            dateTimes = mapOf("B" to "2024:05:01 12:00:01", "C" to "2024:05:01 12:00:02"),
            skippedAssetIds = emptyList(),
        )
        val sequential = BatchTimePlan(
            mode = BatchTimeMode.SEQUENTIAL,
            baseDateTime = "2024:05:01 12:00:00",
            stepSeconds = 1,
        )

        val frozen = SavePlanner.nextRetryTargets(
            batchTimePlan = sequential,
            planResult = planResult,
            retryTargets = emptyMap(),
            failedAssetIds = listOf("B", "C"),
        )
        assertEquals("2024:05:01 12:00:01", frozen["B"])
        assertEquals("2024:05:01 12:00:02", frozen["C"])

        // 已有冻结目标时维持仍失败项的冻结时间，并剔除本次已成功的 C
        assertEquals(
            mapOf("B" to "2024:05:01 12:00:01"),
            SavePlanner.nextRetryTargets(sequential, planResult, frozen, listOf("B")),
        )

        // 非按序模式 / 无失败项 / 缺计划结果 → 空
        assertTrue(
            SavePlanner.nextRetryTargets(
                BatchTimePlan(mode = BatchTimeMode.OFFSET, offsetSeconds = 60),
                planResult,
                emptyMap(),
                listOf("B"),
            ).isEmpty(),
        )
        assertTrue(
            SavePlanner.nextRetryTargets(sequential, planResult, emptyMap(), emptyList()).isEmpty(),
        )
        assertTrue(
            SavePlanner.nextRetryTargets(sequential, null, emptyMap(), listOf("B")).isEmpty(),
        )
    }

    @Test
    fun noPlanFallsBackToBasePatchForEveryBundle() {
        val savePlan = SavePlanner.buildPlan(
            selectedBundles = listOf(bundle("1"), bundle("2")),
            basePatch = MetadataPatch(clearLocation = true),
            batchTimePlan = null,
            planResult = null,
            retryTargets = emptyMap(),
        )

        assertEquals(2, savePlan.writes.size)
        assertTrue(savePlan.skipped.isEmpty())
        assertTrue(savePlan.writes.all { it.patch.clearLocation })
    }

    @Test
    fun syncFlagAloneDoesNotProduceWrites() {
        val savePlan = SavePlanner.buildPlan(
            selectedBundles = listOf(bundle("1", dateTime = "2024:05:01 10:00:00")),
            basePatch = MetadataPatch(syncAllTimeFields = false),
            batchTimePlan = null,
            planResult = null,
            retryTargets = emptyMap(),
        )

        assertTrue(savePlan.writes.isEmpty())
        assertEquals(listOf("1"), savePlan.skipped.map { it.asset.id })
    }

    @Test
    fun frozenRetryTargetsStillApplyAfterBatchPlanClearedOnAppend() {
        val failedOld = bundle("2")
        val newlyAppended = bundle("4")
        val savePlan = SavePlanner.buildPlan(
            selectedBundles = listOf(failedOld, newlyAppended),
            basePatch = MetadataPatch(newArtist = "Alice"),
            batchTimePlan = null,
            planResult = null,
            retryTargets = mapOf("2" to "2026:01:01 12:00:10"),
        )

        val oldWrite = savePlan.writes.first { it.bundle.asset.id == "2" }
        assertEquals("2026:01:01 12:00:10", oldWrite.patch.newDateTimeOriginal)
        assertEquals("Alice", oldWrite.patch.newArtist)

        val newWrite = savePlan.writes.first { it.bundle.asset.id == "4" }
        assertEquals(null, newWrite.patch.newDateTimeOriginal)
        assertEquals("Alice", newWrite.patch.newArtist)
    }

    @Test
    fun nextRetryTargetsPreservesRemainingFrozenTargetsWhenPlanIsNull() {
        val next = SavePlanner.nextRetryTargets(
            batchTimePlan = null,
            planResult = null,
            retryTargets = mapOf("2" to "2026:01:01 12:00:10", "3" to "2026:01:01 12:00:20"),
            failedAssetIds = listOf("3"),
        )
        assertEquals(mapOf("3" to "2026:01:01 12:00:20"), next)
    }
}
