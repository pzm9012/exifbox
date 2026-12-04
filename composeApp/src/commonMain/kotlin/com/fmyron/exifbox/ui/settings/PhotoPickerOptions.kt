package com.fmyron.exifbox.ui.settings

import com.fmyron.exifbox.domain.PhotoPickerMode

/**
 * 设置页暴露的照片选择器选项。仅当平台同时支持两种入口时由宿主传入；
 * 为 null 时设置页不显示该菜单（例如 iOS 只有系统 PHPicker）。
 */
data class PhotoPickerOptions(
    val mode: PhotoPickerMode,
    val onModeChange: (PhotoPickerMode) -> Unit,
)
