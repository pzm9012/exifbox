package com.fmyron.exifbox.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 全局文案契约：同时支持 Composable（通过 [LocalAppStrings]）与非 Composable 业务/平台层（通过 [appStrings]）。
 */
interface AppStrings {
    // --- 通用 ---
    val back: String
    val more: String
    val cancel: String
    val confirm: String
    val apply: String
    val clear: String
    val done: String
    val retry: String
    val delete: String
    val restore: String
    val settings: String
    val about: String
    val justNow: String
    val unset: String
    val multipleValues: String
    val markedForClear: String
    fun modifiedSuffix(value: String): String

    // --- 首页与选图卡片 ---
    val historyTitle: String
    val selectPhotosCardTitle: String
    val selectPhotosCardSummary: String
    val selectPhotosButton: String

    // --- 照片编辑页 ---
    val undo: String
    val redo: String
    val save: String
    val menuCloneExif: String
    val menuAddPhotos: String
    val menuOpenWithOtherApp: String
    val noImageViewerAvailable: String
    val fallbackPhotoNamePrefix: String
    fun icloudDownloading(percent: Int): String
    val sectionTime: String
    val batchTimeAdjustTitle: String
    val captureTimeTitle: String
    val syncAllTimesTitle: String
    val syncAllTimesSummary: String
    fun renameFileTo(fileName: String): String
    val renameFileByTimeTitle: String
    val renameFileBatchSummary: String
    val renameFileNoTimeSummary: String
    val sectionLocation: String
    val gpsCoordsTitle: String
    val clearLocationTitle: String
    val clearLocationSummary: String
    val sectionCameraAndRaw: String
    val cameraAndParamsTitle: String
    val artistTitle: String
    val softwareTitle: String
    val rawTagsEntryTitle: String
    val privacyCleanTitle: String
    val sectionMotionPhoto: String
    val exportStaticPhotoTitle: String
    val exportStaticPhotoSummary: String

    // --- 克隆 EXIF 页 ---
    val cloneExifTitle: String
    val cloneApplyContentDescription: String
    val cloneTargetSectionTitle: String
    val cloneNoTargetTitle: String
    fun cloneSelectedTargetsTitle(count: Int): String
    val cloneExifSectionTitle: String
    val cloneEmptyExifMessage: String
    val selectAll: String
    fun selectedItemsSummary(selected: Int, total: Int): String
    val cloneLocationLabel: String
    fun exifTagLabel(key: String): String?

    // --- 原始 EXIF 数据页 ---
    val rawTagsTitle: String
    val rawTagsShowAll: String
    val rawTagsOnlyModified: String
    val rawTagsSearchLabel: String
    val rawTagsEmptyModified: String
    val rawTagsEmptyMatched: String
    fun rawTagsModifiedCount(count: Int): String
    fun rawTagsMarkedRemoved(displayValue: String): String
    val rawTagsReadOnly: String
    val rawTagsEditField: String
    fun rawTagsOriginalValue(rawValue: String): String
    val rawTagsInputLabel: String

    // --- 修改历史页 ---
    val historyEmptyMessage: String
    /** 历史文件读取失败但已改名留存，之后从空记录重新开始。 */
    fun historyCorruptedQuarantinedNotice(backupPath: String): String
    /** 历史文件读取失败且无法隔离，本次会话不会覆盖磁盘上的记录。 */
    val historyUnreadableNotice: String
    val historyReadFailedNotice: String
    /** 历史写入磁盘失败：本次修改重启后可能撤销不了。 */
    val historyPersistFailedNotice: String
    val historyClearButton: String
    val historyClearConfirmTitle: String
    fun historyBatchSummary(
        timestampLabel: String,
        photoCount: Int,
        reverted: Boolean,
        partiallyReverted: Boolean = false,
        restoredCount: Int = 0,
    ): String
    val historyUndoButton: String
    val historyRevertedContentDescription: String
    fun historyBatchBlockedHint(blockingTitle: String): String
    val cloneBadgeLabel: String

    // --- 内置相册选择器 ---
    val galleryLoadFailed: String
    val galleryTitle: String
    val galleryClear: String
    fun gallerySelectedCount(count: Int): String
    val galleryLoading: String
    val galleryNoPermissionTitle: String
    val galleryPermissionDeniedSummary: String
    val galleryPermissionRetrySummary: String
    val galleryRecheckPermission: String
    val galleryGrantPermission: String
    val galleryPartialPermissionTitle: String
    val galleryPartialEmptySummary: String
    val galleryEmptyPhotos: String
    val galleryFolderTitle: String
    val galleryAllFoldersName: String
    fun galleryFolderWithCount(name: String, count: Int): String
    val galleryLoadMoreFailed: String
    val galleryLoadingMore: String
    val galleryAddMorePhotos: String
    val galleryOpenSettings: String

    // --- 照片查看器 ---
    val viewerTitle: String
    val viewerEmpty: String

    // --- 设置与关于 ---
    val pickerSystemSummary: String
    val pickerDocumentsSummary: String
    val pickerAppSummary: String
    val pickerSystemName: String
    val pickerDocumentsName: String
    val pickerAppName: String
    val pickerSettingTitle: String
    val mediaManagementTitle: String
    val mediaManagementGrantedSummary: String
    val mediaManagementUngrantedSummary: String
    val mediaManagementGrantedState: String
    val mediaManagementUngrantedState: String
    val saveModeModifyOriginal: String
    val saveModeSaveAsNew: String
    val saveModeAskEveryTime: String
    val saveModeSettingTitle: String
    val settingsSectionTheme: String
    val styleMiuix: String
    val styleMaterial: String
    val styleCoui: String
    val settingsUiStyleTitle: String
    val themeFollowSystem: String
    val themeLight: String
    val themeDark: String
    val settingsThemeTitle: String
    val settingsEnableMonetTitle: String
    val settingsDynamicColorTitle: String
    val settingsPaletteStyleTitle: String
    val settingsColorSpecTitle: String
    val settingsBlurTitle: String
    val settingsBlurSummary: String
    val settingsPredictiveBackTitle: String
    val settingsSectionOther: String
    fun aboutVersion(version: String): String
    val aboutDescription: String
    val aboutSectionAuthor: String
    val aboutSectionLicenses: String
    val aboutOpenSourceLicenses: String
    val licensesLoading: String
    val licensesLoadFailed: String

    // --- 弹窗与对话框 ---
    val welcomeDialogTitle: String
    val welcomeDialogMessage: String
    val welcomeDialogMessageIos: String
    val welcomeDialogConfirm: String
    val discardDialogTitle: String
    val discardDialogSummary: String
    val discardAction: String
    val manualTimeError: String
    val batchTimeSheetTitle: String
    val singleTimeSheetTitle: String
    val batchModeUniformTitle: String
    val batchModeUniformSummary: String
    val batchModeOffsetTitle: String
    val batchModeOffsetSummary: String
    val batchModeSequentialTitle: String
    val batchModeSequentialSummary: String
    val batchModeFilenameTitle: String
    val batchModeFilenameSummary: String
    fun yearLabel(year: Int): String
    fun monthLabel(month: Int): String
    fun dayLabel(day: Int): String
    val offsetForwardTitle: String
    val offsetForwardSummary: String
    val offsetBackwardTitle: String
    val offsetBackwardSummary: String
    fun daysUnit(days: Int): String
    fun hoursUnit(hours: Int): String
    fun minutesUnit(minutes: Int): String
    fun secondsUnit(seconds: Int): String
    val offsetZeroHint: String
    fun offsetPreviewHint(formatted: String): String
    val sequentialStepLabel: String
    val filenameExtractTitle: String
    val filenameExtractDescription: String
    val applyTimeButton: String
    val applyBatchRuleButton: String
    val applyTimeRuleButton: String
    val privacySheetSummary: String
    val privacyLocationTitle: String
    val privacyLocationSummary: String
    val privacyTimeTitle: String
    val privacyTimeSummary: String
    val privacyDeviceTitle: String
    val privacyDeviceSummary: String
    val privacyAllTitle: String
    val privacyAllSummary: String
    val privacyConfirmButton: String
    val saveModeSheetTitle: String
    fun saveModeOriginalUnavailable(reason: String): String
    /** iOS：只读副本旁边提供的「授权相册读写后重新选图」入口。 */
    val saveModeRequestAlbumAccess: String
    val saveModeIosLivePhotoWarning: String
    val saveModeRememberChoice: String
    val locationDialogTitle: String
    val locationDialogSummary: String
    val locationLatLabel: String
    val locationLonLabel: String
    val locationApplyButton: String
    val locationLatInvalid: String
    val locationLonInvalid: String
    val artistDialogTitle: String
    val artistDialogSummary: String
    val artistDialogLabel: String
    val softwareDialogTitle: String
    val softwareDialogSummary: String
    val softwareDialogLabel: String

    // --- WorkbenchState 展示与校验 ---
    val inPlaceNoPhotosReason: String
    val inPlaceReadOnlyReason: String
    val inPlaceMotionPhotoAllClearReason: String
    val inPlaceIosLimitedReason: String
    val summaryNoPhotoSelected: String
    fun summarySelectedCount(count: Int): String
    val noCaptureTime: String
    val batchTimeDefaultHint: String
    fun digitizedTimeDetail(formatted: String): String
    fun modifyTimeDetail(formatted: String): String
    fun albumTimeDetail(formatted: String): String
    fun fileModifiedTimeDetail(formatted: String): String
    val locationMarkedClear: String
    val noLocationInfo: String
    val multipleLocations: String
    fun totalSizeLabel(formattedSize: String): String
    val readOnlyLimitedBadge: String
    val liveOrMotionPhotoBadge: String
    val pendingPrivacyCleanBadge: String
    val cameraSelectPhotoHint: String
    val multipleCamerasSummary: String
    val noCameraParams: String
    fun lensDetail(lensModel: String): String

    // --- BatchTimePlanner ---
    fun batchPlanUniformPreview(baseDateTime: String?): String
    fun batchPlanOffsetPreview(formattedOffset: String): String
    fun batchPlanSequentialPreview(baseDateTime: String?, stepSeconds: Int): String
    fun batchTimeRetryCountPreview(count: Int): String
    val batchPlanFilenamePreview: String
    fun formatOffsetDays(sign: String, days: Long, clock: String): String

    // --- Controller 状态与 Toast ---
    fun loadingPhotosStatus(count: Int): String
    fun loadPhotosFailedStatus(failedCount: Int, firstError: String?): String

    /** 选择器宿主本身抛异常（不是「没读到照片」）：带上原因，避免误报「1 张读取失败」。 */
    fun photoPickerFailedToast(detail: String?): String
    /** 分享进来的文件一张都读不出来（Provider 异常/权限被撤销）时的提示。 */
    val shareImportFailedToast: String
    /** 系统文件选择器的授权没能持久化：重启后这些文档的历史撤销会失效。 */
    val safPermissionNotPersistedToast: String
    fun loadedPhotosStatus(append: Boolean, loadedCount: Int, failedCount: Int, firstError: String?): String
    val cloneTargetSameAsSourceToast: String
    val cloneTargetAutoExcludedToast: String
    val cloneTargetsReadOnlyReason: String
    val cloningExifStatus: String
    val userCancelledWritePermissionStatus: String
    val clonePermissionDeniedToast: String
    fun cloneBatchHistoryTitle(count: Int): String
    fun cloneCompletedStatus(successCount: Int, failCount: Int, firstError: String?, warnings: List<String>): String
    fun cloneSuccessToast(count: Int): String
    fun cloneFailedToast(reason: String): String
    fun cloneFailedStatus(reason: String): String
    fun setUniformTimeStatus(dateTime: String): String
    fun appliedBatchPlanStatus(previewLabel: String, skippedCount: Int): String
    fun noWritableChangesStatus(skippedCount: Int): String
    val savingStatus: String
    val savePermissionDeniedToast: String
    val saveAsNewPermissionDeniedToast: String
    val exportingStaticPhotoStatus: String
    val exportStaticSuccessToast: String
    val exportStaticPendingChangesHint: String
    fun exportStaticCompletedStatus(warning: String?): String
    fun exportStaticFailedToast(reason: String): String
    fun exportStaticFailedStatus(reason: String): String
    fun saveBatchHistoryTitle(count: Int): String
    val skippedNoTimeError: String
    fun saveCancelledStatus(successCount: Int): String
    fun savePausedForBackgroundStatus(successCount: Int, remainingCount: Int): String
    fun clonePausedForBackgroundStatus(successCount: Int, remainingCount: Int): String
    fun restorePausedForBackgroundStatus(restoredCount: Int, remainingCount: Int): String
    val batchNotificationChannelName: String
    val batchNotificationChannelDescription: String
    fun batchNotificationProgress(completed: Int, total: Int): String
    val restoreLocationUnavailableWarning: String
    fun restoreNonRestorableTagsWarning(tagNames: List<String>): String
    val iosLivePhotoSaveAsNewWarning: String
    /** iOS：原始 Tag 类型不匹配导致 ImageIO 拒绝写入时的警告。 */
    fun rawTagWriteIgnoredWarning(tagNames: List<String>): String

    /** 收尾重读失败（写入已完成但页面拿不到最新值）的警告；不能静默当成成功。 */
    fun refreshFailedWarning(count: Int): String

    /** EXIF 已写成功但 MediaStore 拍摄时间 / 文件 mtime 同步失败的警告。 */
    val mediaStoreTimestampSyncWarning: String

    /** UTF-8 反射写入不可用、非 ASCII 文本按 ASCII 降级写入的警告。 */
    val nonAsciiFallbackWarning: String
    /** 分项隐私清理时 XMP 里同类属性删不干净（结构超出定点删除能力）的警告。 */
    fun xmpCleanupResidualWarning(propertyNames: List<String>): String
    /** 分项隐私清理时 XMP 副本写回失败，原值可能仍留在文件里。 */
    val xmpCleanupFailedWarning: String
    fun saveCompletedStatus(
        successCount: Int,
        failCount: Int,
        skippedCount: Int,
        firstError: String?,
        warnings: List<String>,
    ): String
    fun saveSuccessToast(count: Int): String
    fun saveFailedToast(reason: String): String
    fun saveFailedStatus(reason: String): String
    val writeFailedDefault: String
    val writeExceptionDefault: String
    val restoringHistoryStatus: String
    fun restoredBatchStatus(title: String): String
    fun restoredBatchWithWarningStatus(title: String, warning: String): String
    fun restorePartialFailedStatus(restoredCount: Int, totalCount: Int, errorMessage: String?): String
    fun restoreFailedStatus(reason: String): String
    fun restoreBlockedByNewerBatchStatus(blockingTitle: String): String
    val restorePermissionDeniedStatus: String

    // --- 平台仓库（Android / iOS）展示与错误文案 ---
    val flashFired: String
    val flashDidNotFire: String
    val whiteBalanceAuto: String
    val whiteBalanceManual: String
    fun cannotOpenFileStream(uriOrPath: String): String
    fun rawReadOnlyError(fileName: String): String
    fun formatInPlaceUnsupportedError(mimeType: String): String
    val androidHeicUnsupportedError: String
    fun formatWriteUnsupportedError(mimeType: String): String
    fun androidHeicIoError(detail: String?): String
    val readOnlyUriError: String
    val motionPhotoInPlaceAllClearError: String
    val exportStaticNotMotionPhotoError: String
    val exportStaticHeicUnsupportedError: String
    val exportStaticUnsupportedFormatError: String
    val exportStaticXmpWarning: String
    val writePermissionNotGrantedError: String
    val cannotOpenWriteDescriptorError: String
    val cannotReadOriginalBytesError: String
    val mediaStoreInsertFailedError: String
    val mediaStorePublishFailedError: String
    val cannotWriteNewPhotoStreamError: String
    val renameSkippedNoTimeWarning: String
    fun renameMediaStoreRejectedWarning(newName: String): String
    fun renameProviderRejectedWarning(newName: String): String
    val renameUnsupportedSourceWarning: String
    val iosCannotReadImageDataError: String
    val iosSharedNoAssetError: String
    val iosInPlaceWriteFailedError: String
    val iosSaveNewFailedError: String
    val iosAssetNotFoundError: String
    val iosBridgeNsDataError: String
    val iosImageSourceInitError: String
    val iosUnknownUtiError: String
    val iosCreateMetadataError: String
    fun iosMetadataWriteFailedError(tag: String): String
    fun iosMetadataRemovalFailedError(tag: String): String
    val iosCreateOutputBufferError: String
    val iosDestinationInitError: String
    val iosCreateOptionsError: String
    val iosLosslessWriteFailedError: String
    val iosPhotoKitSaveFailedError: String
    fun iosCreateCfStringError(value: String): String
}

/** 测试或手动切换时可覆盖语言；生产默认 null（跟随系统语言）。 */
object AppStringsProvider {
    var languageOverride: AppLanguage? = null

    fun current(): AppStrings {
        val lang = languageOverride ?: resolveAppLanguage()
        return when (lang) {
            AppLanguage.ZH -> ZhStrings
            AppLanguage.EN -> EnStrings
        }
    }
}

fun appStrings(language: AppLanguage? = null): AppStrings {
    val resolved = language ?: AppStringsProvider.languageOverride ?: resolveAppLanguage()
    return when (resolved) {
        AppLanguage.ZH -> ZhStrings
        AppLanguage.EN -> EnStrings
    }
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { appStrings() }

@Composable
@ReadOnlyComposable
fun strings(): AppStrings = LocalAppStrings.current
