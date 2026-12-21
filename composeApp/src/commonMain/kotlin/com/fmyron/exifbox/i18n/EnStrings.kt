package com.fmyron.exifbox.i18n

object EnStrings : AppStrings {
    override val back = "Back"
    override val more = "More"
    override val cancel = "Cancel"
    override val confirm = "Confirm"
    override val apply = "Apply"
    override val clear = "Clear"
    override val done = "Done"
    override val retry = "Retry"
    override val delete = "Delete"
    override val restore = "Restore"
    override val settings = "Settings"
    override val about = "About"
    override val justNow = "Just now"
    override val unset = "Not set"
    override val multipleValues = "Multiple values"
    override val markedForClear = "Marked to clear"
    override fun modifiedSuffix(value: String) = "$value (Modified)"

    override val historyTitle = "History"
    override val selectPhotosCardTitle = "Select photos to edit"
    override val selectPhotosCardSummary = "Select one or more photos to edit date, location, raw EXIF data, privacy cleanup, and more."
    override val selectPhotosButton = "Select Photos"

    override val undo = "Undo"
    override val redo = "Redo"
    override val save = "Save"
    override val menuCloneExif = "Clone EXIF"
    override val menuAddPhotos = "Add Photos"
    override val menuOpenWithOtherApp = "Open with another app"
    override val noImageViewerAvailable = "No image viewer app available"
    override val fallbackPhotoNamePrefix = "Photo"
    override fun icloudDownloading(percent: Int) = "Downloading original from iCloud ($percent%)"
    override val sectionTime = "Date & Time"
    override val batchTimeAdjustTitle = "Batch Time Adjustment"
    override val captureTimeTitle = "Date Taken"
    override val syncAllTimesTitle = "Sync all date fields"
    override val syncAllTimesSummary = "Update capture, digitized, and modified dates together"
    override fun renameFileTo(fileName: String) = "Rename file to $fileName"
    override val renameFileByTimeTitle = "Rename file by date taken"
    override val renameFileBatchSummary = "Rename each photo to IMG_YYYYMMDD_HHMMSS based on its date taken; photos without a date will be skipped"
    override val renameFileNoTimeSummary = "No date taken found; set a date first"
    override val sectionLocation = "Location"
    override val gpsCoordsTitle = "GPS Coordinates"
    override val clearLocationTitle = "Clear Location"
    override val clearLocationSummary = "Remove GPS coordinates and location timestamps only"
    override val sectionCameraAndRaw = "Camera & Raw Metadata"
    override val cameraAndParamsTitle = "Camera & Shooting Info"
    override val artistTitle = "Artist"
    override val softwareTitle = "Software"
    override val rawTagsEntryTitle = "Raw EXIF Data"
    override val privacyCleanTitle = "Privacy Cleanup"
    override val sectionMotionPhoto = "Motion Photo"
    override val exportStaticPhotoTitle = "Export as Static Photo"
    override val exportStaticPhotoSummary = "Save as new copy"

    override val cloneExifTitle = "Clone EXIF"
    override val cloneApplyContentDescription = "Apply Clone"
    override val cloneTargetSectionTitle = "Target Photos"
    override val cloneNoTargetTitle = "No target photo selected"
    override fun cloneSelectedTargetsTitle(count: Int) = "$count target photos selected"
    override val cloneExifSectionTitle = "EXIF Metadata"
    override val cloneEmptyExifMessage = "No cloneable EXIF metadata found in this photo"
    override val selectAll = "Select All"
    override fun selectedItemsSummary(selected: Int, total: Int) = "$selected / $total selected"
    override val cloneLocationLabel = "Location (Lat/Lon only)"

    private val tagLabels = mapOf(
        "DateTimeOriginal" to "Date Taken",
        "DateTimeDigitized" to "Date Digitized",
        "DateTime" to "Date Modified",
        "Make" to "Camera Make",
        "Model" to "Camera Model",
        "LensMake" to "Lens Make",
        "LensModel" to "Lens Model",
        "BodySerialNumber" to "Body Serial Number",
        "LensSerialNumber" to "Lens Serial Number",
        "CameraOwnerName" to "Camera Owner",
        "FocalLength" to "Focal Length",
        "FocalLengthIn35mmFilm" to "35mm Equivalent Focal Length",
        "ExposureTime" to "Exposure Time",
        "FNumber" to "Aperture",
        "PhotographicSensitivity" to "ISO",
        "Flash" to "Flash",
        "WhiteBalance" to "White Balance",
        "ExposureBiasValue" to "Exposure Bias (EV)",
        "MeteringMode" to "Metering Mode",
        "ImageDescription" to "Image Description",
        "Software" to "Software",
        "Artist" to "Artist",
        "Copyright" to "Copyright",
        "UserComment" to "User Comment",
    )

    override fun exifTagLabel(key: String): String? = tagLabels[key]

    override val rawTagsTitle = "Raw EXIF Data"
    override val rawTagsShowAll = "Show all tags"
    override val rawTagsOnlyModified = "Modified only"
    override val rawTagsSearchLabel = "Search tag name or value"
    override val rawTagsEmptyModified = "No modified metadata tags"
    override val rawTagsEmptyMatched = "No matching metadata tags"
    override fun rawTagsModifiedCount(count: Int) = "$count modified"
    override fun rawTagsMarkedRemoved(displayValue: String) = "$displayValue → [Marked to delete]"
    override val rawTagsReadOnly = "Read-only tag"
    override val rawTagsEditField = "Edit tag"
    override fun rawTagsOriginalValue(rawValue: String) = "Original: $rawValue"
    override val rawTagsInputLabel = "Enter new tag value"

    override val historyEmptyMessage = "No edit history yet. A metadata snapshot is automatically saved before modifying originals."
    override fun historyCorruptedQuarantinedNotice(backupPath: String) =
        "Edit history could not be read; the original file was kept as $backupPath and history starts fresh"
    override val historyReadFailedNotice = "Could not read edit history. Your existing history file will be kept."
    override val historyUnreadableNotice =
        "Edit history could not be read and could not be backed up; the existing file will not be overwritten this session"
    override val historyPersistFailedNotice =
        "Edit history could not be written to disk; changes may not be undoable after restart"
    override val historyClearButton = "Clear"
    override val historyClearConfirmTitle = "Clear edit history?"
    override fun historyBatchSummary(
        timestampLabel: String,
        photoCount: Int,
        reverted: Boolean,
        partiallyReverted: Boolean,
        restoredCount: Int,
    ): String {
        val photosText = if (photoCount == 1) "1 photo" else "$photoCount photos"
        val statusSuffix = when {
            partiallyReverted -> " · Some fields were not restored"
            reverted -> " · Reverted"
            else -> ""
        }
        return if (!reverted && restoredCount in 1 until photoCount) {
            "Reverted $restoredCount/$photoCount photos · $timestampLabel$statusSuffix"
        } else {
            "$timestampLabel · $photosText$statusSuffix"
        }
    }
    override val historyUndoButton = "Undo"
    override val historyRevertedContentDescription = "Reverted"
    override fun historyBatchBlockedHint(blockingTitle: String) = "Undo newer edit first ($blockingTitle)"
    override val cloneBadgeLabel = "Clone"

    override val galleryLoadFailed = "Failed to load gallery"
    override val galleryTitle = "Select Photos"
    override val galleryClear = "Clear"
    override fun gallerySelectedCount(count: Int) = "$count selected"
    override val galleryLoading = "Loading gallery..."
    override val galleryNoPermissionTitle = "Photos & Videos permission required"
    override val galleryPermissionDeniedSummary = "Permission was denied. Enable Photos & Videos access in App Settings and return."
    override val galleryPermissionRetrySummary = "Gallery access is required to browse photos. Tap below to grant permission."
    override val galleryRecheckPermission = "Recheck"
    override val galleryGrantPermission = "Grant"
    override val galleryPartialPermissionTitle = "Limited photo access"
    override val galleryPartialEmptySummary = "No accessible photos selected yet. Tap below to add more photos."
    override val galleryEmptyPhotos = "No photos found in gallery"
    override val galleryFolderTitle = "Album Folder"
    override val galleryAllFoldersName = "All Photos"
    override fun galleryFolderWithCount(name: String, count: Int) = "$name ($count)"
    override val galleryLoadMoreFailed = "Failed to load more, tap to retry"
    override val galleryLoadingMore = "Loading more…"
    override val galleryAddMorePhotos = "Add More Photos"
    override val galleryOpenSettings = "Open Settings"

    override val viewerTitle = "Photo Viewer"
    override val viewerEmpty = "No photos to view"

    override val pickerSystemSummary = "Save as new only; use Files or Built-in picker to edit originals"
    override val pickerDocumentsSummary = "Supports editing originals directly or on-demand prompt"
    override val pickerAppSummary = "Supports editing originals directly"
    override val pickerSystemName = "System Photo Picker"
    override val pickerDocumentsName = "System File Picker"
    override val pickerAppName = "Built-in Gallery Picker"
    override val pickerSettingTitle = "Photo Picker"
    override val mediaManagementTitle = "Media Management"
    override val mediaManagementGrantedSummary = "Granted; modify originals without per-photo prompts"
    override val mediaManagementUngrantedSummary = "Allow editing originals without system confirmation per photo"
    override val mediaManagementGrantedState = "Enabled"
    override val mediaManagementUngrantedState = "Off"
    override val saveModeModifyOriginal = "Modify Original"
    override val saveModeSaveAsNew = "Save as New"
    override val saveModeAskEveryTime = "Ask Every Time"
    override val saveModeSettingTitle = "Save Mode"
    override val settingsSectionTheme = "Appearance"
    override val styleMiuix = "Miuix"
    override val styleMaterial = "Material"
    override val styleCoui = "COUI"
    override val settingsUiStyleTitle = "UI Style"
    override val themeFollowSystem = "Follow System"
    override val themeLight = "Light"
    override val themeDark = "Dark"
    override val settingsThemeTitle = "Light / Dark Mode"
    override val settingsEnableMonetTitle = "Enable Monet Colors"
    override val settingsDynamicColorTitle = "Dynamic Color"
    override val settingsPaletteStyleTitle = "Palette Style"
    override val settingsColorSpecTitle = "Color Spec"
    override val settingsBlurTitle = "Blur"
    override val settingsBlurSummary = "Enable blur effect on top app bars"
    override val settingsPredictiveBackTitle = "Predictive Back Gesture"
    override val settingsSectionOther = "Other"
    override fun aboutVersion(version: String) = "Version $version"
    override val aboutDescription = "Local photo date and EXIF metadata editor with batch adjustments, selective privacy cleanup, and snapshot undo. All processing happens locally on your device."
    override val aboutSectionAuthor = "Author"
    override val aboutSectionLicenses = "Licenses"
    override val aboutOpenSourceLicenses = "Open source licenses"
    override val licensesLoading = "Loading licenses…"
    override val licensesLoadFailed = "Unable to read bundled licenses."

    override val welcomeDialogTitle = "Welcome"
    override val welcomeDialogMessage = "You can switch the photo picker in Settings. To avoid permission prompts each time you edit original photos, enable Media Management permission. This app runs completely offline with no network access.\nThis app is still under development. Please report any issues to the author."
    override val welcomeDialogMessageIos = "This app runs completely offline with no network access. All photo edits happen locally on your device.\nThis app is still under development. Please report any issues to the author."
    override val welcomeDialogConfirm = "Got it"
    override val discardDialogTitle = "Discard Changes?"
    override val discardDialogSummary = "You have unsaved metadata changes. Discard them?"
    override val discardAction = "Discard"
    override val manualTimeError = "Invalid date or time (1900–2100), format YYYY-MM-DD HH:mm:ss"
    override val batchTimeSheetTitle = "Batch Time Adjustment"
    override val singleTimeSheetTitle = "Edit Date Taken"
    override val batchModeUniformTitle = "Set Uniform Time"
    override val batchModeUniformSummary = "Apply the same date and time to all selected photos"
    override val batchModeOffsetTitle = "Time Offset"
    override val batchModeOffsetSummary = "Shift each photo's original capture time forward or backward"
    override val batchModeSequentialTitle = "Sequential Increment"
    override val batchModeSequentialSummary = "Start from a base time and increment by N seconds per photo"
    override val batchModeFilenameTitle = "Extract from Filename"
    override val batchModeFilenameSummary = "Supports IMG_YYYYMMDD_HHMMSS, screenshots, and WeChat timestamps"
    override fun yearLabel(year: Int) = "$year"
    override fun monthLabel(month: Int) = month.toString().padStart(2, '0')
    override fun dayLabel(day: Int) = day.toString().padStart(2, '0')
    override val offsetForwardTitle = "Forward (+)"
    override val offsetForwardSummary = "Shift each photo's time forward"
    override val offsetBackwardTitle = "Backward (−)"
    override val offsetBackwardSummary = "Shift each photo's time backward"
    override fun daysUnit(days: Int) = "${days}d"
    override fun hoursUnit(hours: Int) = "${hours}h"
    override fun minutesUnit(minutes: Int) = "${minutes}m"
    override fun secondsUnit(seconds: Int) = "${seconds}s"
    override val offsetZeroHint = "Offset is 0; adjust days or time before applying"
    override fun offsetPreviewHint(formatted: String) = "Offset $formatted, applied to each photo's original date"
    override val sequentialStepLabel = "Increment per photo"
    override val filenameExtractTitle = "Extract time from each filename"
    override val filenameExtractDescription = "Supports IMG_YYYYMMDD_HHMMSS, Screenshot_…, mmexport / wx_camera timestamps. Unmatched photos will be skipped and listed in the save result."
    override val applyTimeButton = "Apply Time"
    override val applyBatchRuleButton = "Apply Batch Rule"
    override val applyTimeRuleButton = "Apply Rule"
    override val privacySheetSummary = "Select metadata categories to remove. Cleanup takes priority over pending edits in those categories."
    override val privacyLocationTitle = "Location"
    override val privacyLocationSummary = "Remove GPS coordinates, altitude, and location timestamps"
    override val privacyTimeTitle = "Date & Time"
    override val privacyTimeSummary = "Remove capture, digitized, modified dates and sub-seconds"
    override val privacyDeviceTitle = "Device & Software"
    override val privacyDeviceSummary = "Remove camera/lens model, serial numbers, artist, and software"
    override val privacyAllTitle = "All Metadata"
    override val privacyAllSummary = "Preserves orientation, ICC color profile, and HDR gain map"
    override val privacyConfirmButton = "Mark Cleanup"
    override val saveModeSheetTitle = "Choose Save Mode"
    override fun saveModeOriginalUnavailable(reason: String) = "Modify original unavailable: $reason"
    override val saveModeRequestAlbumAccess = "Grant photo access and pick again"
    override val saveModeIosLivePhotoWarning = "Save as New exports a still frame only for Live Photos without the paired video"
    override val saveModeRememberChoice = "Remember my choice"
    override val locationDialogTitle = "Edit GPS Coordinates (WGS-84)"
    override val locationDialogSummary = "EXIF GPS uses WGS-84 coordinates. Latitude: -90 to 90, Longitude: -180 to 180."
    override val locationLatLabel = "Latitude (e.g. 39.904200)"
    override val locationLonLabel = "Longitude (e.g. 116.407400)"
    override val locationApplyButton = "Apply Location"
    override val locationLatInvalid = "Enter a valid latitude (-90.0 to 90.0)"
    override val locationLonInvalid = "Enter a valid longitude (-180.0 to 180.0)"
    override val artistDialogTitle = "Edit Artist"
    override val artistDialogSummary = "Maps to the EXIF / TIFF Artist tag. Leave blank or tap Clear to remove."
    override val artistDialogLabel = "Artist name"
    override val softwareDialogTitle = "Edit Software"
    override val softwareDialogSummary = "Maps to the EXIF / TIFF Software tag. Leave blank or tap Clear to remove."
    override val softwareDialogLabel = "Software name"

    override val inPlaceNoPhotosReason = "Select photos first"
    override val inPlaceReadOnlyReason = "Contains read-only shared items or formats that don't support in-place edits"
    override val inPlaceMotionPhotoAllClearReason = "Clearing all metadata in-place on Motion Photos may affect embedded video; use Save as New or selective cleanup"
    override val inPlaceIosLimitedReason = "iOS only supports in-place edits for date and location; use Save as New for other EXIF or privacy cleanup"
    override val summaryNoPhotoSelected = "No photo selected"
    override fun summarySelectedCount(count: Int) = if (count == 1) "1 photo selected" else "$count photos selected"
    override val noCaptureTime = "No date taken"
    override val batchTimeDefaultHint = "Batch mode: updates capture, digitized, and modified dates by default"
    override fun digitizedTimeDetail(formatted: String) = "Digitized: $formatted"
    override fun modifyTimeDetail(formatted: String) = "Modified: $formatted"
    override fun albumTimeDetail(formatted: String) = "Album Date: $formatted"
    override fun fileModifiedTimeDetail(formatted: String) = "File Modified: $formatted"
    override val locationMarkedClear = "Marked to clear location"
    override val noLocationInfo = "No location"
    override val multipleLocations = "Multiple locations"
    override fun totalSizeLabel(formattedSize: String) = "Total $formattedSize"
    override val readOnlyLimitedBadge = "Read-only / limited · Save as New only"
    override val liveOrMotionPhotoBadge = "Live / Motion Photo"
    override val pendingPrivacyCleanBadge = "Privacy cleanup pending"
    override val cameraSelectPhotoHint = "Select photos to view camera parameters and raw EXIF"
    override val multipleCamerasSummary = "Multiple cameras (tap to view raw metadata)"
    override val noCameraParams = "No camera or shooting info"
    override fun lensDetail(lensModel: String) = "Lens: $lensModel"

    override fun batchPlanUniformPreview(baseDateTime: String?) = "Uniform: ${baseDateTime ?: unset}"
    override fun batchPlanOffsetPreview(formattedOffset: String) = "Offset: $formattedOffset"
    override fun batchPlanSequentialPreview(baseDateTime: String?, stepSeconds: Int) =
        "Sequential: base ${baseDateTime ?: unset}, +${stepSeconds.coerceAtLeast(1)}s each"
    override fun batchTimeRetryCountPreview(count: Int) = "Pending retry time ($count)"
    override val batchPlanFilenamePreview = "Extract from filename (per photo)"
    override fun formatOffsetDays(sign: String, days: Long, clock: String) = "$sign${days}d $clock"

    override fun loadingPhotosStatus(count: Int) = "Reading metadata for $count photo(s)..."
    override fun loadPhotosFailedStatus(failedCount: Int, firstError: String?): String = buildString {
        append("Failed to read photos")
        if (failedCount > 0) append(" ($failedCount)")
        firstError?.let { append(": $it") }
    }
    override val shareImportFailedToast = "Could not read the shared photos; share again or use the in-app picker"
    override val safPermissionNotPersistedToast =
        "File access could not be persisted; undo may fail for these documents after a restart"
    override fun photoPickerFailedToast(detail: String?): String = buildString {
        append("Couldn't open the photo picker")
        detail?.takeIf { it.isNotBlank() }?.let { append(": $it") }
    }
    override fun loadedPhotosStatus(append: Boolean, loadedCount: Int, failedCount: Int, firstError: String?): String =
        buildString {
            append(if (append) "Added $loadedCount photo(s)" else "Loaded $loadedCount photo(s)")
            if (failedCount > 0) {
                append(", $failedCount failed")
                firstError?.let { append(" ($it)") }
            }
        }
    override val cloneTargetSameAsSourceToast = "Target photo cannot be the same as the source photo"
    override val cloneTargetAutoExcludedToast = "Automatically excluded photos identical to the source"
    override val cloneTargetsReadOnlyReason = "Selected target photos contain read-only or unsupported formats; please save as new"
    override val cloningExifStatus = "Cloning EXIF..."
    override val userCancelledWritePermissionStatus = "Write permission was cancelled"
    override val clonePermissionDeniedToast = "Clone failed: write permission not granted"
    override fun cloneBatchHistoryTitle(count: Int) = "Batch clone ($count photos)"
    override fun cloneCompletedStatus(
        successCount: Int,
        failCount: Int,
        firstError: String?,
        warnings: List<String>,
    ): String = buildString {
        append("Clone finished: $successCount succeeded, $failCount failed")
        if (!firstError.isNullOrBlank()) append(" ($firstError)")
        if (warnings.isNotEmpty()) {
            append("; ${warnings.first()}")
            if (warnings.size > 1) append(" (+${warnings.size - 1} more)")
        }
    }
    override fun cloneSuccessToast(count: Int) = if (count == 1) "Cloned successfully" else "Cloned to $count photos"
    override fun cloneFailedToast(reason: String) = "Clone failed: $reason"
    override fun cloneFailedStatus(reason: String) = "Clone failed: $reason"
    override fun setUniformTimeStatus(dateTime: String) = "Set uniform time: $dateTime"
    override fun appliedBatchPlanStatus(previewLabel: String, skippedCount: Int): String = buildString {
        append("Applied $previewLabel")
        if (skippedCount > 0) append(", $skippedCount photo(s) without time will still apply other edits")
    }
    override fun noWritableChangesStatus(skippedCount: Int): String = buildString {
        append("No writable changes")
        if (skippedCount > 0) append(": $skippedCount photo(s) unmatched with no other edits")
    }
    override val savingStatus = "Saving..."
    override val savePermissionDeniedToast = "Save failed: write permission not granted"
    override val saveAsNewPermissionDeniedToast = "Save failed: no permission to add to the gallery"
    override val exportingStaticPhotoStatus = "Exporting static photo..."
    override val exportStaticSuccessToast = "Exported as a new static photo"
    override val exportStaticPendingChangesHint = "Note: exported from the original photo; unsaved EXIF edits are not included"
    override fun exportStaticCompletedStatus(warning: String?) = if (warning != null) {
        "Exported as a new static photo ($warning)"
    } else {
        "Exported as a new static photo; original unchanged"
    }
    override fun exportStaticFailedToast(reason: String) = "Failed to export static photo: $reason"
    override fun exportStaticFailedStatus(reason: String) = "Static photo export failed: $reason"
    override fun saveBatchHistoryTitle(count: Int) = "Batch edit ($count photos)"
    override val skippedNoTimeError = "No matching time and no other pending edits"
    override fun saveCancelledStatus(successCount: Int) = "Save cancelled; $successCount photo(s) were already written"
    override fun savePausedForBackgroundStatus(successCount: Int, remainingCount: Int) =
        "Background time expiring: saved $successCount photo(s) and paused safely ($remainingCount remaining)"
    override fun clonePausedForBackgroundStatus(successCount: Int, remainingCount: Int) =
        "Background time expiring: cloned $successCount photo(s) and paused safely ($remainingCount remaining)"
    override fun restorePausedForBackgroundStatus(restoredCount: Int, remainingCount: Int) =
        "Background time expiring: restored $restoredCount photo(s) and paused safely ($remainingCount remaining)"
    override val batchNotificationChannelName = "Batch photo processing"
    override val batchNotificationChannelDescription = "Keeps large metadata write or undo batches running in the background"
    override fun batchNotificationProgress(completed: Int, total: Int) = "Processed $completed / $total photos"
    override val restoreLocationUnavailableWarning =
        "Location not restored: media location permission was unavailable when the original was read"
    override fun restoreNonRestorableTagsWarning(tagNames: List<String>): String {
        val preview = tagNames.take(3).joinToString(", ")
        val suffix = if (tagNames.size > 3) " (+${tagNames.size - 3} more)" else ""
        return "Some read-only or binary tags could not be restored ($preview$suffix)"
    }
    override val iosLivePhotoSaveAsNewWarning = "Saved Live Photo as a still frame; paired video was not included"
    override fun rawTagWriteIgnoredWarning(tagNames: List<String>): String {
        val preview = tagNames.take(3).joinToString(", ")
        val suffix = if (tagNames.size > 3) " and ${tagNames.size - 3} more" else ""
        return "These raw tags were not written because their type did not match: $preview$suffix"
    }
    override fun refreshFailedWarning(count: Int) = "$count photo(s) failed to refresh; displayed values may be stale"
    override val mediaStoreTimestampSyncWarning =
        "Saved, but syncing the album capture time failed; gallery order may not update yet"
    override val nonAsciiFallbackWarning = "Saved, but some non-ASCII text (e.g. Chinese) may have been written as ?"
    override fun xmpCleanupResidualWarning(propertyNames: List<String>): String {
        val preview = propertyNames.take(3).joinToString(", ")
        val suffix = if (propertyNames.size > 3) " and ${propertyNames.size - 3} more" else ""
        return "Some XMP copies could not be removed ($preview$suffix); other apps may still show the original values"
    }
    override val xmpCleanupFailedWarning =
        "Writing the XMP copy back failed; the original values may still be in the file"
    override fun saveCompletedStatus(
        successCount: Int,
        failCount: Int,
        skippedCount: Int,
        firstError: String?,
        warnings: List<String>,
    ): String = buildString {
        append("Done: $successCount succeeded, $failCount failed")
        if (skippedCount > 0) append(", $skippedCount skipped")
        if (failCount > 0) append("; failed items kept for retry")
        if (!firstError.isNullOrBlank()) append(" ($firstError)")
        if (warnings.isNotEmpty()) {
            append("; ${warnings.first()}")
            if (warnings.size > 1) append(" (+${warnings.size - 1} more)")
        }
    }
    override fun saveSuccessToast(count: Int) = if (count == 1) "Saved successfully" else "Saved $count photos"
    override fun saveFailedToast(reason: String) = "Save failed: $reason"
    override fun saveFailedStatus(reason: String) = "Save failed: $reason"
    override val writeFailedDefault = "Write failed"
    override val writeExceptionDefault = "Write error"
    override val restoringHistoryStatus = "Undoing changes..."
    override fun restoredBatchStatus(title: String) = "Reverted batch: $title"
    override fun restoredBatchWithWarningStatus(title: String, warning: String) =
        "Reverted batch: $title ($warning)"
    override fun restorePartialFailedStatus(restoredCount: Int, totalCount: Int, errorMessage: String?) =
        "Partial undo failure ($restoredCount/$totalCount): ${errorMessage ?: writeFailedDefault}"
    override fun restoreFailedStatus(reason: String) = "Restore failed: $reason"
    override fun restoreBlockedByNewerBatchStatus(blockingTitle: String) = "Undo newer conflicting batch first: $blockingTitle"
    override val restorePermissionDeniedStatus = "Write permission denied; undo cancelled"

    override val flashFired = "Flash fired"
    override val flashDidNotFire = "No flash"
    override val whiteBalanceAuto = "Auto WB"
    override val whiteBalanceManual = "Manual WB"
    override fun cannotOpenFileStream(uriOrPath: String) = "Cannot open file stream: $uriOrPath"
    override fun rawReadOnlyError(fileName: String) = "RAW format ($fileName) is read-only to protect vendor MakerNote data"
    override fun formatInPlaceUnsupportedError(mimeType: String) = "Format ($mimeType) does not support in-place editing; please use Save as New"
    override val androidHeicUnsupportedError = "Writing HEIC/HEIF containers is not supported on Android (ExifInterface limitation)"
    override fun formatWriteUnsupportedError(mimeType: String) = "Metadata writing is not supported for format ($mimeType)"
    override fun androidHeicIoError(detail: String?) = "Android ExifInterface does not support writing HEIC/HEIF (${detail ?: "IO error"})"
    override val readOnlyUriError = "Source URI is read-only; only Save as New is supported"
    override val motionPhotoInPlaceAllClearError = "Clearing all metadata in-place on Motion Photos may affect embedded video; use Save as New or selective cleanup"
    override val exportStaticNotMotionPhotoError = "This photo is not a motion/live photo or has no embedded video"
    override val exportStaticHeicUnsupportedError = "Lossless static export of HEIC/HEIF motion photos is not supported on Android yet"
    override val exportStaticUnsupportedFormatError = "This motion photo container format is not supported for lossless static export"
    override val exportStaticXmpWarning = "Static photo exported, but some motion photo XMP tags could not be removed"
    override val writePermissionNotGrantedError = "Write permission not granted"
    override val cannotOpenWriteDescriptorError = "Cannot open original file for read/write"
    override val cannotReadOriginalBytesError = "Cannot read original file bytes"
    override val mediaStoreInsertFailedError = "Failed to create MediaStore entry"
    override val mediaStorePublishFailedError = "Could not publish the new photo to the system library"
    override val cannotWriteNewPhotoStreamError = "Cannot write new photo output stream"
    override val renameSkippedNoTimeWarning = "No capture time parsed; file was not renamed"
    override fun renameMediaStoreRejectedWarning(newName: String) = "Failed to rename to $newName (rejected by MediaStore)"
    override fun renameProviderRejectedWarning(newName: String) = "Failed to rename to $newName (rejected by document provider)"
    override val renameUnsupportedSourceWarning = "Renaming is not supported for this source"
    override val iosCannotReadImageDataError = "Cannot read image data (check network if stored in iCloud)"
    override val iosSharedNoAssetError = "Shared photo is not linked to Photos library; only Save as New is supported"
    override val iosInPlaceWriteFailedError = "iOS in-place write failed"
    override val iosSaveNewFailedError = "iOS save as new failed"
    override val iosAssetNotFoundError = "Original photo was deleted or cannot be found in Photos"
    override val iosBridgeNsDataError = "Failed to bridge NSData"
    override val iosImageSourceInitError = "Failed to initialize CGImageSource"
    override val iosUnknownUtiError = "Unrecognized image UTI format"
    override val iosCreateMetadataError = "Failed to create mutable CGImageMetadata"
    override fun iosMetadataWriteFailedError(tag: String) = "Could not write metadata tag $tag"
    override fun iosMetadataRemovalFailedError(tag: String) = "Could not remove metadata tag $tag"
    override val iosCreateOutputBufferError = "Failed to create output data buffer"
    override val iosDestinationInitError = "Failed to initialize CGImageDestination"
    override val iosCreateOptionsError = "Failed to create ImageIO options dictionary"
    override val iosLosslessWriteFailedError = "ImageIO lossless metadata write failed"
    override val iosPhotoKitSaveFailedError = "PhotoKit save failed"
    override fun iosCreateCfStringError(value: String) = "Failed to create CFString: $value"
}
