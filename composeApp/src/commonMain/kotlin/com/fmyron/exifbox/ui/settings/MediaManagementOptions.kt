package com.fmyron.exifbox.ui.settings

/**
 * Android 12+（API 31+）媒体管理权限（MANAGE_MEDIA）设置入口。
 * 为 null 时设置页不展示该选项（如 iOS 或 Android 11 及以下）。
 */
data class MediaManagementOptions(
    val isGranted: Boolean,
    val onOpenSettings: () -> Unit,
)
