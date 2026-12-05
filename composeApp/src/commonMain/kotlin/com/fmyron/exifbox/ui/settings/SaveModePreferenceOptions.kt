package com.fmyron.exifbox.ui.settings

import com.fmyron.exifbox.domain.SaveModePreference

/**
 * 设置页与保存弹窗共享的保存方式偏好配置。
 */
data class SaveModePreferenceOptions(
    val preference: SaveModePreference,
    val onPreferenceChange: (SaveModePreference) -> Unit,
)
