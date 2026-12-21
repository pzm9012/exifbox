package com.fmyron.exifbox.domain.usecase

/** [XmpCleaner.clean] 的结果：清理后的 XMP 文本，以及仍然残留、无法安全删除的属性名。 */
data class XmpCleanResult(
    val xmp: String,
    val unresolved: Set<String>,
)

/**
 * 分项隐私清理时的 XMP 副本清理。
 *
 * EXIF/TIFF 里的 GPS、设备、时间标签清掉后，同一份数据常常还以 XMP 属性（`exif:GPSLatitude`、
 * `xmp:CreatorTool`、`tiff:Software`）存在于同一个 APP1 XMP 包里；只删 EXIF 会让「已清理定位/设备」
 * 在其它看图软件里继续可见。这里按属性名删掉属性式与元素式（含 `rdf:Seq` 容器）两种写法。
 *
 * 只做 XML 文本级的定点删除：不解析整棵树、不改其它字段，删不掉的形式会作为 [XmpCleanResult.unresolved]
 * 返回，由调用方给出「可能残留」的警告，而不是报告完整清理成功。
 */
object XmpCleaner {

    /** 单个属性名对应的一组已编译正则，避免在每次清理时按属性名重新构造 Regex。 */
    private class PropertyPatterns(
        val attribute: Regex,
        val element: Regex,
        val emptyElement: Regex,
        val residual: Regex,
    )

    // 常用清理分组（位置/时间/设备/动态照片）的属性名在首次访问时一次编译完成；
    // 调用方传入表外名字时仍回退到即时编译，保持 clean()/hasProperty() 对任意属性名通用。
    private val catalogPatterns: Map<String, PropertyPatterns> =
        (XmpCleanCatalog.LOCATION + XmpCleanCatalog.TIME + XmpCleanCatalog.DEVICE + XmpCleanCatalog.MOTION_PHOTO)
            .associateWith(::compilePatterns)

    private fun patternsFor(name: String): PropertyPatterns = catalogPatterns[name] ?: compilePatterns(name)

    private fun compilePatterns(name: String): PropertyPatterns {
        val escaped = Regex.escape(name)
        val options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        return PropertyPatterns(
            // 属性写法：`prefix:name="..."` / `prefix:name='...'`
            attribute = Regex(
                """\s+(?:[A-Za-z0-9_.-]+:)?$escaped\s*=\s*(?:"[^"]*"|'[^']*')""",
                RegexOption.IGNORE_CASE,
            ),
            // 元素写法：`<prefix:name ...>...</prefix:name>`（rdf:Seq/Bag/Alt 作为内容一并删除）
            element = Regex(
                """<((?:[A-Za-z0-9_.-]+:)?)$escaped(?:\s[^>]*)?>.*?</\1$escaped\s*>""",
                options,
            ),
            // 空元素：`<prefix:name .../>`
            emptyElement = Regex(
                """<(?:[A-Za-z0-9_.-]+:)?$escaped(?:\s[^>]*)?/>""",
                RegexOption.IGNORE_CASE,
            ),
            // 只认 XML 语法位（标签名或属性名）上的出现，避免正文里恰好写到同名单词造成误报
            residual = Regex(
                """(?:<|[\s"'])(?:[A-Za-z0-9_.-]+:)?$escaped(?:\s*=|/>|\s+[A-Za-z0-9_.-]+=|[\s>])""",
                RegexOption.IGNORE_CASE,
            ),
        )
    }

    /**
     * 删除 [propertyNames] 对应的 XMP 属性/元素（属性名不带命名空间前缀，如 `GPSLatitude`）。
     *
     * 同时处理：`<rdf:Description exif:GPSLatitude="...">` 这类属性写法、
     * `<exif:GPSLatitude>...</exif:GPSLatitude>` 元素写法，以及 `<exif:GPSLatitude/>` 空元素。
     */
    fun clean(xmp: String, propertyNames: Set<String>): XmpCleanResult {
        if (xmp.isBlank() || propertyNames.isEmpty()) return XmpCleanResult(xmp, emptySet())
        var text = xmp
        for (name in propertyNames) {
            val patterns = patternsFor(name)
            // XMP 属性名大小写并不统一（`dc:creator` 是小写，`tiff:Artist` 是首字母大写），统一按忽略大小写匹配
            text = patterns.attribute.replace(text, "")
            text = patterns.element.replace(text, "")
            text = patterns.emptyElement.replace(text, "")
        }
        val unresolved = propertyNames.filterTo(mutableSetOf()) { hasProperty(text, it) }
        return XmpCleanResult(text, unresolved)
    }

    /** 文本里是否还存在该属性（属性名或元素名形式），用于回报「删不干净」的残留。 */
    fun hasProperty(xmp: String, propertyName: String): Boolean =
        patternsFor(propertyName).residual.containsMatchIn(xmp)
}

/**
 * 隐私清理分组 → XMP 属性名映射。
 *
 * 名字与 EXIF 裸名保持同源，只补 XMP 特有的等价属性（`xmp:CreatorTool` 对应 `Software`、
 * `xmp:CreateDate`/`xmp:ModifyDate` 对应拍摄/修改时间、`dc:creator`/`dc:rights` 对应作者/版权）。
 */
object XmpCleanCatalog {

    /** 位置组：XMP 里 GPS 属性通常只带十进制坐标，没有 EXIF 的 `*Ref`。 */
    val LOCATION: Set<String> = setOf(
        "GPSVersionID",
        "GPSLatitude",
        "GPSLatitudeRef",
        "GPSLongitude",
        "GPSLongitudeRef",
        "GPSAltitude",
        "GPSAltitudeRef",
        "GPSTimeStamp",
        "GPSDateStamp",
        "GPSSatellites",
        "GPSStatus",
        "GPSMeasureMode",
        "GPSDOP",
        "GPSSpeedRef",
        "GPSSpeed",
        "GPSTrackRef",
        "GPSTrack",
        "GPSImgDirectionRef",
        "GPSImgDirection",
        "GPSMapDatum",
        "GPSDestLatitudeRef",
        "GPSDestLatitude",
        "GPSDestLongitudeRef",
        "GPSDestLongitude",
        "GPSDestBearingRef",
        "GPSDestBearing",
        "GPSDestDistanceRef",
        "GPSDestDistance",
        "GPSDifferential",
        "GPSHPositioningError",
        "GPSProcessingMethod",
        "GPSAreaInformation",
    )

    /** 时间组：补 XMP 自己的创建/修改/元数据时间。 */
    val TIME: Set<String> = setOf(
        "DateTimeOriginal",
        "DateTimeDigitized",
        "DateTime",
        "CreateDate",
        "ModifyDate",
        "MetadataDate",
        "DateCreated",
        "OffsetTimeOriginal",
        "OffsetTimeDigitized",
        "OffsetTime",
        "SubSecTimeOriginal",
        "SubSecTimeDigitized",
        "SubSecTime",
    )

    /** 设备/作者组：补 `Creator` / `Rights` / `CreatorTool` 等 XMP 等价属性。 */
    val DEVICE: Set<String> = setOf(
        "Make",
        "Model",
        "Software",
        "CreatorTool",
        "Artist",
        "Creator",
        "Rights",
        "Copyright",
        "BodySerialNumber",
        "LensSerialNumber",
        "LensModel",
        "LensMake",
        "CameraOwnerName",
        "ImageUniqueID",
        "UserComment",
    )

    /** 动态照片标记组：静态导出时清除 XMP 副本中的 Motion Photo / MicroVideo 声明。 */
    val MOTION_PHOTO: Set<String> = setOf(
        "MotionPhoto",
        "MotionPhotoVersion",
        "MotionPhotoPresentationTimestampUs",
        "MicroVideo",
        "MicroVideoVersion",
        "MicroVideoOffset",
        "MicroVideoPresentationTimestampUs",
    )
}
