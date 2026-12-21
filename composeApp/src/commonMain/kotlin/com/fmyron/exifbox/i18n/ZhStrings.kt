package com.fmyron.exifbox.i18n

object ZhStrings : AppStrings {
    override val back = "返回"
    override val more = "更多"
    override val cancel = "取消"
    override val confirm = "确认"
    override val apply = "应用"
    override val clear = "清除"
    override val done = "完成"
    override val retry = "重试"
    override val delete = "删除"
    override val restore = "还原"
    override val settings = "设置"
    override val about = "关于"
    override val justNow = "刚刚"
    override val unset = "未设置"
    override val multipleValues = "多个值"
    override val markedForClear = "已标记清除"
    override fun modifiedSuffix(value: String) = "$value (已修改)"

    override val historyTitle = "修改历史"
    override val selectPhotosCardTitle = "选择照片开始编辑"
    override val selectPhotosCardSummary = "可选多张照片，支持修改时间、定位、原始 EXIF 数据、清理隐私项等。"
    override val selectPhotosButton = "选择照片"

    override val undo = "撤销"
    override val redo = "恢复"
    override val save = "保存"
    override val menuCloneExif = "克隆 EXIF"
    override val menuAddPhotos = "添加照片"
    override val menuOpenWithOtherApp = "用其他应用打开"
    override val noImageViewerAvailable = "没有可用的图片查看器"
    override val fallbackPhotoNamePrefix = "照片"
    override fun icloudDownloading(percent: Int) = "正在从 iCloud 下载原图 ($percent%)"
    override val sectionTime = "时间"
    override val batchTimeAdjustTitle = "批量时间调整"
    override val captureTimeTitle = "拍摄时间"
    override val syncAllTimesTitle = "同步全部时间信息"
    override val syncAllTimesSummary = "同时更新拍摄、数字化与修改时间"
    override fun renameFileTo(fileName: String) = "重命名文件为$fileName"
    override val renameFileByTimeTitle = "按拍摄时间重命名文件"
    override val renameFileBatchSummary = "按每张照片的拍摄时间重命名为 IMG_YYYYMMDD_HHMMSS 格式，无法解析时间的照片会跳过"
    override val renameFileNoTimeSummary = "当前照片无拍摄时间，请先设置拍摄时间"
    override val sectionLocation = "位置信息"
    override val gpsCoordsTitle = "地理坐标"
    override val clearLocationTitle = "清除位置信息"
    override val clearLocationSummary = "仅抹除 GPS 经纬度与定位时间戳"
    override val sectionCameraAndRaw = "拍摄参数与原始数据"
    override val cameraAndParamsTitle = "相机与拍摄参数"
    override val artistTitle = "作者"
    override val softwareTitle = "软件"
    override val rawTagsEntryTitle = "原始 EXIF 数据"
    override val privacyCleanTitle = "清理隐私项"
    override val sectionMotionPhoto = "动态照片"
    override val exportStaticPhotoTitle = "导出为静态照片"
    override val exportStaticPhotoSummary = "另存为新图"

    override val cloneExifTitle = "克隆 EXIF"
    override val cloneApplyContentDescription = "应用克隆"
    override val cloneTargetSectionTitle = "目标照片"
    override val cloneNoTargetTitle = "未选择目标照片"
    override fun cloneSelectedTargetsTitle(count: Int) = "已选择 $count 张目标照片"
    override val cloneExifSectionTitle = "EXIF 信息"
    override val cloneEmptyExifMessage = "当前源照片没有可克隆的 EXIF 信息"
    override val selectAll = "全选"
    override fun selectedItemsSummary(selected: Int, total: Int) = "已选择 $selected / $total 项"
    override val cloneLocationLabel = "位置信息（仅经纬度）"

    private val tagLabels = mapOf(
        "DateTimeOriginal" to "拍摄时间",
        "DateTimeDigitized" to "数字化时间",
        "DateTime" to "修改时间",
        "Make" to "相机品牌",
        "Model" to "相机型号",
        "LensMake" to "镜头品牌",
        "LensModel" to "镜头型号",
        "BodySerialNumber" to "机身序列号",
        "LensSerialNumber" to "镜头序列号",
        "CameraOwnerName" to "相机所有者",
        "FocalLength" to "焦距",
        "FocalLengthIn35mmFilm" to "等效 35mm 焦距",
        "ExposureTime" to "曝光时间",
        "FNumber" to "光圈",
        "PhotographicSensitivity" to "ISO 感光度",
        "Flash" to "闪光灯",
        "WhiteBalance" to "白平衡",
        "ExposureBiasValue" to "曝光补偿 (EV)",
        "MeteringMode" to "测光模式",
        "ImageDescription" to "图片描述",
        "Software" to "处理软件",
        "Artist" to "作者",
        "Copyright" to "版权",
        "UserComment" to "用户备注",
    )

    override fun exifTagLabel(key: String): String? = tagLabels[key]

    override val rawTagsTitle = "原始 EXIF 数据"
    override val rawTagsShowAll = "显示全部 Tag"
    override val rawTagsOnlyModified = "仅看已修改"
    override val rawTagsSearchLabel = "搜索字段名称或值"
    override val rawTagsEmptyModified = "当前没有已修改的元数据字段"
    override val rawTagsEmptyMatched = "未匹配到符合条件的元数据字段"
    override fun rawTagsModifiedCount(count: Int) = "$count 项已改"
    override fun rawTagsMarkedRemoved(displayValue: String) = "$displayValue → [已标记删除]"
    override val rawTagsReadOnly = "只读字段"
    override val rawTagsEditField = "编辑字段"
    override fun rawTagsOriginalValue(rawValue: String) = "原值：$rawValue"
    override val rawTagsInputLabel = "输入新的 Tag 值"

    override val historyEmptyMessage = "暂无原图修改记录。每次执行“修改原图”前会自动保存元数据快照。"
    override fun historyCorruptedQuarantinedNotice(backupPath: String) =
        "历史记录读取失败，已把原文件另存为 $backupPath，并重新开始记录"
    override val historyUnreadableNotice = "历史记录读取失败且无法备份，本次不会覆盖磁盘上的旧记录"
    override val historyReadFailedNotice = "暂时无法读取历史记录，本次不会覆盖磁盘上的旧记录"
    override val historyPersistFailedNotice = "历史记录写入磁盘失败，重启后可能看不到本次修改的撤销记录"
    override val historyClearButton = "清除"
    override val historyClearConfirmTitle = "确认清除历史吗？"
    override fun historyBatchSummary(
        timestampLabel: String,
        photoCount: Int,
        reverted: Boolean,
        partiallyReverted: Boolean,
        restoredCount: Int,
    ): String {
        val summary = if (!reverted && restoredCount in 1 until photoCount) {
            "已撤销 $restoredCount/$photoCount 张 · $timestampLabel"
        } else {
            "$timestampLabel · 共 $photoCount 张"
        }
        return summary + when {
            partiallyReverted -> " · 部分字段未恢复"
            reverted -> " · 已撤销"
            else -> ""
        }
    }
    override val historyUndoButton = "撤销"
    override val historyRevertedContentDescription = "已撤销"
    override fun historyBatchBlockedHint(blockingTitle: String) = "需先撤销较新修改（$blockingTitle）"
    override val cloneBadgeLabel = "克隆"

    override val galleryLoadFailed = "相册读取失败"
    override val galleryTitle = "选择照片"
    override val galleryClear = "清空"
    override fun gallerySelectedCount(count: Int) = "已选 $count 张"
    override val galleryLoading = "正在加载相册..."
    override val galleryNoPermissionTitle = "未授予照片和视频权限"
    override val galleryPermissionDeniedSummary = "系统已拒绝该权限，无法再次弹窗；请在应用设置中开启「照片和视频」后返回"
    override val galleryPermissionRetrySummary = "拒绝授权后无法读取相册，可点击按钮重新授权"
    override val galleryRecheckPermission = "重新检查"
    override val galleryGrantPermission = "授权"
    override val galleryPartialPermissionTitle = "仅允许访问部分照片"
    override val galleryPartialEmptySummary = "当前未包含可访问的图片，可点击按钮补充授权"
    override val galleryEmptyPhotos = "相册中暂未找到图片文件"
    override val galleryFolderTitle = "相册文件夹"
    override val galleryAllFoldersName = "全部照片"
    override fun galleryFolderWithCount(name: String, count: Int) = "$name（$count）"
    override val galleryLoadMoreFailed = "加载更多失败，点击重试"
    override val galleryLoadingMore = "正在加载更多…"
    override val galleryAddMorePhotos = "添加更多照片"
    override val galleryOpenSettings = "去设置"

    override val viewerTitle = "查看照片"
    override val viewerEmpty = "暂无可查看的照片"

    override val pickerSystemSummary = "仅支持存为新图，修改原图请用文件或内置选择器"
    override val pickerDocumentsSummary = "支持直接修改原图或按需弹窗授权"
    override val pickerAppSummary = "支持直接修改原图"
    override val pickerSystemName = "系统照片选择器"
    override val pickerDocumentsName = "系统文件选择器"
    override val pickerAppName = "应用内置选择器"
    override val pickerSettingTitle = "照片选择器"
    override val mediaManagementTitle = "媒体管理权限"
    override val mediaManagementGrantedSummary = "已授权，修改相册原图时无需逐张确认"
    override val mediaManagementUngrantedSummary = "开启后修改原图无需逐张弹出系统确认窗"
    override val mediaManagementGrantedState = "已开启"
    override val mediaManagementUngrantedState = "未开启"
    override val saveModeModifyOriginal = "修改原图"
    override val saveModeSaveAsNew = "存为新图"
    override val saveModeAskEveryTime = "每次询问"
    override val saveModeSettingTitle = "保存方式"
    override val settingsSectionTheme = "主题"
    override val styleMiuix = "Miuix"
    override val styleMaterial = "Material"
    override val styleCoui = "COUI"
    override val settingsUiStyleTitle = "界面风格"
    override val themeFollowSystem = "跟随系统"
    override val themeLight = "浅色"
    override val themeDark = "深色"
    override val settingsThemeTitle = "深浅模式"
    override val settingsEnableMonetTitle = "启用 Monet 颜色"
    override val settingsDynamicColorTitle = "动态颜色"
    override val settingsPaletteStyleTitle = "色彩风格"
    override val settingsColorSpecTitle = "色彩规范"
    override val settingsBlurTitle = "模糊"
    override val settingsBlurSummary = "启用顶栏的模糊效果"
    override val settingsPredictiveBackTitle = "预测性返回手势"
    override val settingsSectionOther = "其他"
    override fun aboutVersion(version: String) = "版本 $version"
    override val aboutDescription = "照片时间与 EXIF 数据编辑工具，支持批量处理、隐私项清理与原图修改撤销；所有照片读写均在设备本地完成，不上传云端。"
    override val aboutSectionAuthor = "作者"
    override val aboutSectionLicenses = "许可证"
    override val aboutOpenSourceLicenses = "开源许可证"
    override val licensesLoading = "正在加载许可证…"
    override val licensesLoadFailed = "无法读取内置许可证。"

    override val welcomeDialogTitle = "欢迎"
    override val welcomeDialogMessage = "设置中可切换照片选择器；如需避免每次修改原图弹出授权对话框，可允许媒体管理权限。本应用纯离线运行，不具备联网功能。\n应用尚不完善，如有问题请向作者反馈。"
    override val welcomeDialogMessageIos = "本应用纯离线运行，不具备联网功能，所有照片读写均在设备本地完成。\n应用尚不完善，如有问题请向作者反馈。"
    override val welcomeDialogConfirm = "知道了"
    override val discardDialogTitle = "提示"
    override val discardDialogSummary = "照片信息已修改，确定放弃？"
    override val discardAction = "放弃"
    override val manualTimeError = "日期或时间不合法（需在 1900–2100 范围内），格式 YYYY-MM-DD HH:mm:ss"
    override val batchTimeSheetTitle = "批量时间设置"
    override val singleTimeSheetTitle = "修改拍摄时间"
    override val batchModeUniformTitle = "统一设置时间"
    override val batchModeUniformSummary = "为所选照片设置同一基准时间"
    override val batchModeOffsetTitle = "相对偏移"
    override val batchModeOffsetSummary = "在原拍摄时间上统一提前或推后一段时间"
    override val batchModeSequentialTitle = "按序递增"
    override val batchModeSequentialSummary = "设定基准时间，按选中顺序每张递增 N 秒"
    override val batchModeFilenameTitle = "从文件名提取"
    override val batchModeFilenameSummary = "支持 IMG_YYYYMMDD_HHMMSS、截屏命名与微信时间戳"
    override fun yearLabel(year: Int) = "${year}年"
    override fun monthLabel(month: Int) = "${month.toString().padStart(2, '0')}月"
    override fun dayLabel(day: Int) = "${day.toString().padStart(2, '0')}日"
    override val offsetForwardTitle = "推后（+）"
    override val offsetForwardSummary = "每张照片的时间向后移动"
    override val offsetBackwardTitle = "提前（−）"
    override val offsetBackwardSummary = "每张照片的时间向前移动"
    override fun daysUnit(days: Int) = "${days}天"
    override fun hoursUnit(hours: Int) = "${hours}时"
    override fun minutesUnit(minutes: Int) = "${minutes}分"
    override fun secondsUnit(seconds: Int) = "${seconds}秒"
    override val offsetZeroHint = "偏移为 0，请调整天数/时间后再应用"
    override fun offsetPreviewHint(formatted: String) = "偏移 $formatted，分别作用于每张原拍摄时间"
    override val sequentialStepLabel = "每张递增"
    override val filenameExtractTitle = "逐张从文件名提取时间"
    override val filenameExtractDescription = "支持 IMG_YYYYMMDD_HHMMSS、Screenshot_…、mmexport / wx_camera 时间戳；无法匹配的照片会跳过并在保存结果中列出。"
    override val applyTimeButton = "应用时间"
    override val applyBatchRuleButton = "应用批量规则"
    override val applyTimeRuleButton = "应用时间规则"
    override val privacySheetSummary = "选择需要移除的元数据项。若有同类待保存修改，本次以清理为准。"
    override val privacyLocationTitle = "位置信息"
    override val privacyLocationSummary = "移除 GPS 经纬度、海拔与定位时间戳"
    override val privacyTimeTitle = "时间信息"
    override val privacyTimeSummary = "移除拍摄、数字化与修改时间及子秒"
    override val privacyDeviceTitle = "设备与软件信息"
    override val privacyDeviceSummary = "移除机身/镜头型号、序列号、作者与处理软件"
    override val privacyAllTitle = "全部元数据"
    override val privacyAllSummary = "强制保留图片方向、ICC 色彩配置与 HDR 增益图"
    override val privacyConfirmButton = "标记清理"
    override val saveModeSheetTitle = "选择保存方式"
    override fun saveModeOriginalUnavailable(reason: String) = "修改原图暂不可用：$reason"
    override val saveModeRequestAlbumAccess = "授权相册读写后重新选图"
    override val saveModeIosLivePhotoWarning = "实况照片「存为新图」仅导出静态帧，不包含配对视频"
    override val saveModeRememberChoice = "记住选择"
    override val locationDialogTitle = "修改地理坐标（WGS-84）"
    override val locationDialogSummary = "EXIF GPS 标准使用 WGS-84 坐标系，纬度范围 -90~90，经度范围 -180~180。"
    override val locationLatLabel = "纬度 Latitude（例如 39.904200）"
    override val locationLonLabel = "经度 Longitude（例如 116.407400）"
    override val locationApplyButton = "应用坐标"
    override val locationLatInvalid = "请输入有效纬度（-90.0 到 90.0）"
    override val locationLonInvalid = "请输入有效经度（-180.0 到 180.0）"
    override val artistDialogTitle = "修改作者"
    override val artistDialogSummary = "对应 EXIF / TIFF 的作者（Artist）字段，留空或点击清除可移除。"
    override val artistDialogLabel = "作者名称"
    override val softwareDialogTitle = "修改软件"
    override val softwareDialogSummary = "对应 EXIF / TIFF 的处理软件（Software）字段，留空或点击清除可移除。"
    override val softwareDialogLabel = "软件名称"

    override val inPlaceNoPhotosReason = "请先选择照片"
    override val inPlaceReadOnlyReason = "当前含只读分享来源或不支持原地写的格式，已禁用"
    override val inPlaceMotionPhotoAllClearReason = "动态照片清理全部元数据可能影响尾部视频流，请改用存为新图或分项清理"
    override val inPlaceIosLimitedReason = "iOS 仅支持原地修改时间与定位；修改其他 EXIF 或隐私清理请存为新图"
    override val summaryNoPhotoSelected = "未选择照片"
    override fun summarySelectedCount(count: Int) = "已选择 $count 张照片"
    override val noCaptureTime = "无拍摄时间"
    override val batchTimeDefaultHint = "批量模式：默认同步更新拍摄时间、数字化时间与修改时间"
    override fun digitizedTimeDetail(formatted: String) = "数字化时间：$formatted"
    override fun modifyTimeDetail(formatted: String) = "修改时间：$formatted"
    override fun albumTimeDetail(formatted: String) = "相册显示时间：$formatted"
    override fun fileModifiedTimeDetail(formatted: String) = "文件修改时间：$formatted"
    override val locationMarkedClear = "已标记清除定位"
    override val noLocationInfo = "无位置信息"
    override val multipleLocations = "多个位置"
    override fun totalSizeLabel(formattedSize: String) = "共 $formattedSize"
    override val readOnlyLimitedBadge = "含只读/受限格式 · 仅支持存为新图"
    override val liveOrMotionPhotoBadge = "实况/动态照片"
    override val pendingPrivacyCleanBadge = "待隐私清理"
    override val cameraSelectPhotoHint = "选择照片后查看拍摄参数与原始 EXIF"
    override val multipleCamerasSummary = "多个机型（点击查看单张原始数据）"
    override val noCameraParams = "无相机与拍摄参数"
    override fun lensDetail(lensModel: String) = "镜头：$lensModel"

    override fun batchPlanUniformPreview(baseDateTime: String?) = "统一设置：${baseDateTime ?: unset}"
    override fun batchPlanOffsetPreview(formattedOffset: String) = "相对偏移：$formattedOffset"
    override fun batchPlanSequentialPreview(baseDateTime: String?, stepSeconds: Int) =
        "按序递增：基准 ${baseDateTime ?: unset}，每张 +${stepSeconds.coerceAtLeast(1)} 秒"
    override fun batchTimeRetryCountPreview(count: Int) = "待重试时间（$count 张）"
    override val batchPlanFilenamePreview = "按文件名提取时间（逐张匹配）"
    override fun formatOffsetDays(sign: String, days: Long, clock: String) = "$sign${days}天 $clock"

    override fun loadingPhotosStatus(count: Int) = "正在读取 $count 张照片元数据..."
    override fun loadPhotosFailedStatus(failedCount: Int, firstError: String?): String = buildString {
        append("读取照片失败")
        if (failedCount > 0) append("（$failedCount 张）")
        firstError?.let { append("：$it") }
    }
    override val shareImportFailedToast = "分享的照片读取失败，请重新分享或改用应用内选择器"
    override val safPermissionNotPersistedToast = "未能保存文件访问授权，重启后这批文档的撤销可能失效"
    override fun photoPickerFailedToast(detail: String?): String = buildString {
        append("打开选图失败")
        detail?.takeIf { it.isNotBlank() }?.let { append("：$it") }
    }
    override fun loadedPhotosStatus(append: Boolean, loadedCount: Int, failedCount: Int, firstError: String?): String =
        buildString {
            append(if (append) "已添加 $loadedCount 张照片" else "已加载 $loadedCount 张照片")
            if (failedCount > 0) {
                append("，失败 $failedCount 张")
                firstError?.let { append("（$it）") }
            }
        }
    override val cloneTargetSameAsSourceToast = "目标照片不能与当前原照片相同"
    override val cloneTargetAutoExcludedToast = "已自动排除与原照片相同的照片"
    override val cloneTargetsReadOnlyReason = "所选目标照片包含只读或不支持原图写入的格式，请另存为新图"
    override val cloningExifStatus = "正在克隆 EXIF..."
    override val userCancelledWritePermissionStatus = "用户取消了原图修改授权"
    override val clonePermissionDeniedToast = "克隆失败，未获得原图修改授权"
    override fun cloneBatchHistoryTitle(count: Int) = "批量克隆 $count 张照片"
    override fun cloneCompletedStatus(
        successCount: Int,
        failCount: Int,
        firstError: String?,
        warnings: List<String>,
    ): String = buildString {
        append("克隆完成：成功 $successCount 张，失败 $failCount 张")
        if (!firstError.isNullOrBlank()) append("（$firstError）")
        if (warnings.isNotEmpty()) {
            append("；${warnings.first()}")
            if (warnings.size > 1) append("（另有 ${warnings.size - 1} 张）")
        }
    }
    override fun cloneSuccessToast(count: Int) = if (count == 1) "克隆成功" else "克隆成功 $count 张"
    override fun cloneFailedToast(reason: String) = "克隆失败，$reason"
    override fun cloneFailedStatus(reason: String) = "克隆失败：$reason"
    override fun setUniformTimeStatus(dateTime: String) = "已设置统一时间：$dateTime"
    override fun appliedBatchPlanStatus(previewLabel: String, skippedCount: Int): String = buildString {
        append("已应用$previewLabel")
        if (skippedCount > 0) append("，$skippedCount 张无法计算时间，仍会应用其他修改")
    }
    override fun noWritableChangesStatus(skippedCount: Int): String = buildString {
        append("没有可写入的变更")
        if (skippedCount > 0) append("：$skippedCount 张未匹配到时间且无其他修改")
    }
    override val savingStatus = "正在保存..."
    override val savePermissionDeniedToast = "保存失败，未获得原图修改授权"
    override val saveAsNewPermissionDeniedToast = "保存失败，未获得写入相册的权限"
    override val exportingStaticPhotoStatus = "正在导出静态照片..."
    override val exportStaticSuccessToast = "已导出为新的静态照片"
    override val exportStaticPendingChangesHint = "提示：导出基于原图，不含当前未保存的 EXIF 修改"
    override fun exportStaticCompletedStatus(warning: String?) = if (warning != null) {
        "已导出为新的静态照片（$warning）"
    } else {
        "已导出为新的静态照片，原动态照片未改动"
    }
    override fun exportStaticFailedToast(reason: String) = "导出静态照片失败：$reason"
    override fun exportStaticFailedStatus(reason: String) = "导出静态照片失败：$reason"
    override fun saveBatchHistoryTitle(count: Int) = "批量修改 $count 张照片"
    override val skippedNoTimeError = "未匹配到时间且无其他待写入修改"
    override fun saveCancelledStatus(successCount: Int) = "已取消保存，此前已完成 $successCount 张"
    override fun savePausedForBackgroundStatus(successCount: Int, remainingCount: Int) =
        "后台时间即将耗尽，已保存 $successCount 张并安全暂停，回前台可继续剩余 $remainingCount 张"
    override fun clonePausedForBackgroundStatus(successCount: Int, remainingCount: Int) =
        "后台时间即将耗尽，已克隆 $successCount 张并安全暂停，回前台可继续剩余 $remainingCount 张"
    override fun restorePausedForBackgroundStatus(restoredCount: Int, remainingCount: Int) =
        "后台时间即将耗尽，已撤销 $restoredCount 张并安全暂停，回前台可继续剩余 $remainingCount 张"
    override val batchNotificationChannelName = "批量照片处理"
    override val batchNotificationChannelDescription = "大批量写入或撤销照片元数据时用于后台保活与进度展示"
    override fun batchNotificationProgress(completed: Int, total: Int) = "已处理 $completed / $total 张"
    override val restoreLocationUnavailableWarning = "定位未能恢复：读取原图时未授予媒体位置权限，无法读取原坐标"
    override fun restoreNonRestorableTagsWarning(tagNames: List<String>): String {
        val preview = tagNames.take(3).joinToString("、")
        val suffix = if (tagNames.size > 3) "等 ${tagNames.size} 项" else ""
        return "部分原始标签为只读或二进制格式，无法恢复原值（$preview$suffix）"
    }
    override val iosLivePhotoSaveAsNewWarning = "实况照片另存为新图仅保留静态帧，不包含配对视频"
    override fun rawTagWriteIgnoredWarning(tagNames: List<String>): String {
        val preview = tagNames.take(3).joinToString("、")
        val suffix = if (tagNames.size > 3) "等 ${tagNames.size} 项" else ""
        return "以下原始 Tag 类型不匹配，未能写入：$preview$suffix"
    }
    override fun refreshFailedWarning(count: Int) = "有 $count 张照片刷新最新状态失败，页面显示的可能不是最新值"
    override val mediaStoreTimestampSyncWarning = "写入成功，但相册拍摄时间同步失败，相册排序可能暂时不变"
    override val nonAsciiFallbackWarning = "写入成功，但部分非 ASCII 文本（如中文）可能被写成 ?"
    override fun xmpCleanupResidualWarning(propertyNames: List<String>): String {
        val preview = propertyNames.take(3).joinToString("、")
        val suffix = if (propertyNames.size > 3) "等 ${propertyNames.size} 项" else ""
        return "XMP 中的同类数据未能全部清除（$preview$suffix），其它应用可能仍能看到原值"
    }
    override val xmpCleanupFailedWarning = "XMP 副本写回失败，原值可能仍保留在文件中"
    override fun saveCompletedStatus(
        successCount: Int,
        failCount: Int,
        skippedCount: Int,
        firstError: String?,
        warnings: List<String>,
    ): String = buildString {
        append("完成：成功 $successCount 张，失败 $failCount 张")
        if (skippedCount > 0) append("，跳过 $skippedCount 张")
        if (failCount > 0) append("；失败项已保留在选区，可直接重试")
        if (!firstError.isNullOrBlank()) append("（$firstError）")
        if (warnings.isNotEmpty()) {
            append("；${warnings.first()}")
            if (warnings.size > 1) append("（另有 ${warnings.size - 1} 张）")
        }
    }
    override fun saveSuccessToast(count: Int) = if (count == 1) "保存成功" else "保存成功 $count 张"
    override fun saveFailedToast(reason: String) = "保存失败，$reason"
    override fun saveFailedStatus(reason: String) = "保存失败：$reason"
    override val writeFailedDefault = "写入失败"
    override val writeExceptionDefault = "写入异常"
    override val restoringHistoryStatus = "正在撤销修改..."
    override fun restoredBatchStatus(title: String) = "已撤销批次：$title"
    override fun restoredBatchWithWarningStatus(title: String, warning: String) = "已撤销批次：$title（$warning）"
    override fun restorePartialFailedStatus(restoredCount: Int, totalCount: Int, errorMessage: String?) =
        "撤销部分失败（成功 $restoredCount/$totalCount）：${errorMessage ?: writeFailedDefault}"
    override fun restoreFailedStatus(reason: String) = "撤销失败：$reason"
    override fun restoreBlockedByNewerBatchStatus(blockingTitle: String) = "请先撤销较新的关联修改：$blockingTitle"
    override val restorePermissionDeniedStatus = "未获得写入权限，撤销已取消"

    override val flashFired = "已闪光"
    override val flashDidNotFire = "未闪光"
    override val whiteBalanceAuto = "自动白平衡"
    override val whiteBalanceManual = "手动白平衡"
    override fun cannotOpenFileStream(uriOrPath: String) = "无法打开文件流: $uriOrPath"
    override fun rawReadOnlyError(fileName: String) = "RAW 格式（$fileName）一期锁定为只读查看，防止损坏厂商私有 MakerNote"
    override fun formatInPlaceUnsupportedError(mimeType: String) = "当前格式 ($mimeType) 一期暂不支持原地写入，请选择“存为新图”"
    override val androidHeicUnsupportedError = "Android 端暂不支持写入 HEIC/HEIF 容器（ExifInterface 限制），请改用 iOS 端或等待 Exiv2 支持"
    override fun formatWriteUnsupportedError(mimeType: String) = "当前格式 ($mimeType) 一期暂不支持元数据写回"
    override fun androidHeicIoError(detail: String?) = "Android ExifInterface 暂不支持写入 HEIC/HEIF 容器，后续将由 Exiv2 补齐（${detail ?: "IO 错误"}）"
    override val readOnlyUriError = "当前来源为只读 URI，仅支持存为新图"
    override val motionPhotoInPlaceAllClearError = "动态照片原地清理全部元数据可能影响尾部视频流，请改用“存为新图”或分项清理"
    override val exportStaticNotMotionPhotoError = "当前照片不是动态照片或未检测到内嵌视频"
    override val exportStaticHeicUnsupportedError = "Android 暂不支持无损导出 HEIC/HEIF 动态照片"
    override val exportStaticUnsupportedFormatError = "当前动态照片封装格式暂不支持无损剥离"
    override val exportStaticXmpWarning = "静态图已导出，但动态照片 XMP 标记可能未完全清理"
    override val writePermissionNotGrantedError = "未获得原图修改授权"
    override val cannotOpenWriteDescriptorError = "无法以读写模式打开原图句柄"
    override val cannotReadOriginalBytesError = "无法读取原图字节流"
    override val mediaStoreInsertFailedError = "MediaStore 创建新记录失败"
    override val mediaStorePublishFailedError = "无法将新照片发布到系统相册"
    override val cannotWriteNewPhotoStreamError = "无法写入新图输出流"
    override val renameSkippedNoTimeWarning = "未解析到拍摄时间，未重命名文件"
    override fun renameMediaStoreRejectedWarning(newName: String) = "重命名为 $newName 失败（媒体库未接受改名）"
    override fun renameProviderRejectedWarning(newName: String) = "重命名为 $newName 失败（文档提供方拒绝改名）"
    override val renameUnsupportedSourceWarning = "当前来源不支持重命名文件"
    override val iosCannotReadImageDataError = "无法读取图片数据（若为 iCloud 照片请检查网络连接）"
    override val iosSharedNoAssetError = "当前分享来源未关联系统相册原图，仅支持存为新图"
    override val iosInPlaceWriteFailedError = "iOS 原地写入失败"
    override val iosSaveNewFailedError = "iOS 保存新图失败"
    override val iosAssetNotFoundError = "原图已被删除或无法在相册中定位"
    override val iosBridgeNsDataError = "无法桥接 NSData"
    override val iosImageSourceInitError = "CGImageSource 初始化失败"
    override val iosUnknownUtiError = "无法识别图片 UTI 格式"
    override val iosCreateMetadataError = "无法创建可变 CGImageMetadata"
    override fun iosMetadataWriteFailedError(tag: String) = "无法写入元数据标签 $tag"
    override fun iosMetadataRemovalFailedError(tag: String) = "无法清除元数据标签 $tag"
    override val iosCreateOutputBufferError = "无法创建输出数据缓冲"
    override val iosDestinationInitError = "CGImageDestination 初始化失败"
    override val iosCreateOptionsError = "无法创建 ImageIO options 字典"
    override val iosLosslessWriteFailedError = "ImageIO 无损写入元数据失败"
    override val iosPhotoKitSaveFailedError = "PhotoKit 保存失败"
    override fun iosCreateCfStringError(value: String) = "无法创建 CFString: $value"
}
