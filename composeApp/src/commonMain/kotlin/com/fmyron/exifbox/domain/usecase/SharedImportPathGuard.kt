package com.fmyron.exifbox.domain.usecase

/**
 * 校验外部拉起分享导入的文件名与规范化路径，防止 URL Scheme 参数通过 `..` / `/` 越出共享导入目录。
 */
object SharedImportPathGuard {

    /** 只接受单段安全文件名，拒绝空串、`.`、`..`、路径分隔符与 NUL 字符。 */
    fun isSafeFileName(rawName: String): Boolean {
        val name = rawName.trim()
        if (name.isEmpty()) return false
        if (name == "." || name == "..") return false
        if ('/' in name || '\\' in name || '\u0000' in name) return false
        return true
    }

    /** 确认规范化后的目标路径严格位于基准目录之下（不允许等于目录本身或逃逸到上级目录）。 */
    fun isPathInsideDirectory(baseDirPath: String, candidatePath: String): Boolean {
        val normalizedBase = baseDirPath.trimEnd('/')
        if (normalizedBase.isEmpty()) return false
        if (!candidatePath.startsWith("$normalizedBase/")) return false
        val relative = candidatePath.removePrefix("$normalizedBase/")
        if (relative.isEmpty()) return false
        val segments = relative.split('/')
        return segments.none { it.isEmpty() || it == "." || it == ".." }
    }
}
