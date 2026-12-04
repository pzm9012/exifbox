package com.fmyron.exifbox.domain

/**
 * 照片选择器偏好的编解码与默认值。放在 commonMain 便于单测；
 * 存储由平台宿主负责（Android SharedPreferences）。
 */
object PhotoPickerDefaults {

    const val PREF_SYSTEM = "system"
    const val PREF_DOCUMENTS = "documents"
    const val PREF_APPLICATION = "app"

    fun decode(stored: String?, systemPickerSupported: Boolean): PhotoPickerMode {
        return when (stored) {
            PREF_SYSTEM -> PhotoPickerMode.SYSTEM
            PREF_DOCUMENTS -> PhotoPickerMode.DOCUMENTS
            PREF_APPLICATION -> PhotoPickerMode.APPLICATION
            // 高版本默认系统选择器，旧版本回落到应用内相册
            else -> if (systemPickerSupported) {
                PhotoPickerMode.SYSTEM
            } else {
                PhotoPickerMode.APPLICATION
            }
        }
    }

    fun encode(mode: PhotoPickerMode): String {
        return when (mode) {
            PhotoPickerMode.SYSTEM -> PREF_SYSTEM
            PhotoPickerMode.DOCUMENTS -> PREF_DOCUMENTS
            PhotoPickerMode.APPLICATION -> PREF_APPLICATION
        }
    }
}
