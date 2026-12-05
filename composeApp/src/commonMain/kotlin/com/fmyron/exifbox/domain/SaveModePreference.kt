package com.fmyron.exifbox.domain

/**
 * 保存方式偏好设置：默认每次保存弹窗询问，也可记住「修改原图」或「存为新图」以跳过弹窗。
 */
enum class SaveModePreference {
    ASK_EVERY_TIME,
    MODIFY_ORIGINAL,
    SAVE_AS_NEW,
}

object SaveModePreferenceDefaults {
    fun decode(stored: String?): SaveModePreference = when (stored) {
        SaveModePreference.MODIFY_ORIGINAL.name -> SaveModePreference.MODIFY_ORIGINAL
        SaveModePreference.SAVE_AS_NEW.name -> SaveModePreference.SAVE_AS_NEW
        else -> SaveModePreference.ASK_EVERY_TIME
    }

    fun encode(preference: SaveModePreference): String = preference.name
}
