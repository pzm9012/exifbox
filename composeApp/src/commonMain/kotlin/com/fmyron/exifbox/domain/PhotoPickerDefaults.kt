package com.fmyron.exifbox.domain

/**
 * 照片选择器偏好的编解码与默认值。放在 commonMain 便于单测；
 * 存储由平台宿主负责（Android SharedPreferences）。
 */
object PhotoPickerDefaults {

    const val PREF_SYSTEM = "system"
    const val PREF_DOCUMENTS = "documents"
    const val PREF_APPLICATION = "app"

    fun decode(stored: String?): PhotoPickerMode {
        return when (stored) {
            PREF_SYSTEM -> PhotoPickerMode.SYSTEM
            PREF_DOCUMENTS -> PhotoPickerMode.DOCUMENTS
            PREF_APPLICATION -> PhotoPickerMode.APPLICATION
            // 默认系统文件选择器（SAF），无需相册权限即可直接修改原图或按需弹窗授权
            else -> PhotoPickerMode.DOCUMENTS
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
