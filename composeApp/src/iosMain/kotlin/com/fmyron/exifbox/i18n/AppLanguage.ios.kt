package com.fmyron.exifbox.i18n

import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.preferredLanguages

actual fun systemLanguageTag(): String {
    val preferred = NSLocale.preferredLanguages.firstOrNull()?.toString()
    return if (!preferred.isNullOrBlank()) preferred else NSLocale.currentLocale.languageCode
}
