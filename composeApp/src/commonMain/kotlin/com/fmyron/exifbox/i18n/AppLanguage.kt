package com.fmyron.exifbox.i18n

/** 应用界面语言；非中文语言统一回落到英语。 */
enum class AppLanguage {
    ZH,
    EN,
}

/** 返回系统当前语言标签（例如 zh-CN、zh-Hant-TW、en-US、ja-JP）。 */
expect fun systemLanguageTag(): String

/** 中文（含简繁体）返回 [AppLanguage.ZH]，其余非中文语言统一返回 [AppLanguage.EN]。 */
fun resolveAppLanguage(languageTag: String = systemLanguageTag()): AppLanguage {
    val normalized = languageTag.trim().lowercase()
    return if (normalized == "zh" || normalized.startsWith("zh-") || normalized.startsWith("zh_")) {
        AppLanguage.ZH
    } else {
        AppLanguage.EN
    }
}
