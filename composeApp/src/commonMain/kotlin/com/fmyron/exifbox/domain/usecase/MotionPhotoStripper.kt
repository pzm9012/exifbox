package com.fmyron.exifbox.domain.usecase

/** Android JPEG 动态照片封装格式。 */
enum class MotionPhotoFormat {
    /** Google Motion Photo v2（XMP `Container:Directory` + `Item:Semantic="MotionPhoto"`）。 */
    GOOGLE_MOTION_PHOTO_V2,

    /** Google MicroVideo v1（XMP `GCamera:MicroVideoOffset`）。 */
    GOOGLE_MICRO_VIDEO_V1,

    /** 三星动态照片（JPEG 尾部 `MotionPhoto_Data` 标记 + MP4 + 可选 `SEFT` 尾块）。 */
    SAMSUNG_MOTION_PHOTO,
}

/** [MotionPhotoStripper.inspectJpeg] 的解析结果。 */
sealed interface MotionPhotoStripResult {
    /** 成功定位并校验了内嵌 MP4 载荷；前 [staticJpegLength] 字节即为无损静态 JPEG（保留 Ultra HDR Gainmap）。 */
    data class Stripped(
        val staticJpegLength: Long,
        val format: MotionPhotoFormat,
    ) : MotionPhotoStripResult

    /** 输入文件不是 JPEG（例如 HEIC/PNG 等容器）。 */
    data object NotJpeg : MotionPhotoStripResult

    /** 未检测到动态照片标记或内嵌视频。 */
    data object NotMotionPhoto : MotionPhotoStripResult

    /** 检测到动态照片标记，但无法安全定位或校验合法 MP4 `ftyp` 头部，拒绝猜测式截断。 */
    data object InvalidPayload : MotionPhotoStripResult
}

/** JPEG 文件内定位到的标准 XMP APP1 段（`http://ns.adobe.com/xap/1.0/\u0000`）。 */
data class JpegXmpSegment(
    /** 该 APP1 段在文件中的起始偏移（指向 `0xFF 0xE1`）。 */
    val segmentStart: Long,
    /** 该 APP1 段总字节数（含 2 字节标记 + 2 字节长度 + 29 字节命名空间头 + XMP 载荷）。 */
    val segmentTotalLength: Int,
    /** 段内 XMP 原始字节数（不含 29 字节 XMP 命名空间头）。 */
    val xmpByteLength: Int,
    /** 解码后的 UTF-8 XMP 文本。 */
    val xmp: String,
)

/**
 * Android JPEG 动态照片无损静态化工具（纯 Kotlin，commonMain 跨平台可测）。
 *
 * 原则：
 * 1. 只在校验到合法 MP4 `ftyp` 盒头且静态区以 JPEG EOI (`0xFF 0xD9`) 结束时才给出截断长度；
 * 2. Ultra HDR（Gainmap）+ Motion Photo 组合下，Gainmap 位于主图 EOI 与 MP4 之间，
 *    按 `Container:Directory` 的 `MotionPhoto` 项长度从文件尾裁剪，完整保留 Gainmap；
 * 3. 采用按区间随机读取 + 分块扫描，避免高像素动态照片整份读入 JVM 堆引发 OOM；
 * 4. 同步清理 XMP 中的动态照片属性与 `MotionPhoto` 容器条目，保留 `GainMap` 及其他元数据。
 */
object MotionPhotoStripper {

    private val SAMSUNG_MARKER = "MotionPhoto_Data".encodeToByteArray()
    private val XMP_APP1_HEADER = "http://ns.adobe.com/xap/1.0/\u0000".encodeToByteArray()
    private const val MAX_PADDING_BEFORE_MP4 = 64
    private const val DEFAULT_SCAN_CHUNK_BYTES = 64 * 1024
    private const val MAX_JPEG_HEADER_SEGMENTS = 256

    private val MOTION_PHOTO_XMP_PROPERTIES: Set<String> = setOf(
        "MotionPhoto",
        "MotionPhotoVersion",
        "MotionPhotoPresentationTimestampUs",
        "MicroVideo",
        "MicroVideoVersion",
        "MicroVideoOffset",
        "MicroVideoPresentationTimestampUs",
    )

    /**
     * 判断 XMP 文本是否明确声明了启用态动态照片（Google v1/v2）。
     * 排除 `GCamera:MotionPhoto="0"` / `GCamera:MicroVideo="0"` 等关闭标记，避免把静态图误判为动态照片。
     */
    fun hasMotionPhotoXmp(xmp: String?): Boolean {
        if (xmp.isNullOrBlank()) return false
        val motionPhotoEnabled = Regex(
            """(?:[A-Za-z0-9_.-]+:)?MotionPhoto\s*=\s*["']1["']|<(?:[A-Za-z0-9_.-]+:)?MotionPhoto(?:\s[^>]*)?>\s*1\s*</(?:[A-Za-z0-9_.-]+:)?MotionPhoto\s*>""",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(xmp)
        if (motionPhotoEnabled) return true

        val microVideoEnabled = Regex(
            """(?:[A-Za-z0-9_.-]+:)?MicroVideo\s*=\s*["']1["']|<(?:[A-Za-z0-9_.-]+:)?MicroVideo(?:\s[^>]*)?>\s*1\s*</(?:[A-Za-z0-9_.-]+:)?MicroVideo\s*>""",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(xmp)
        if (microVideoEnabled) return true

        if (isMotionPhotoSemanticBlock(xmp)) return true
        return parseMicroVideoV1Offset(xmp) != null
    }

    /**
     * 快速检测文件尾部字节是否含三星动态照片 `MotionPhoto_Data` 标记（SEFT 目录位于文件末尾）。
     * 用于读取元数据时 O(1) 识别无 XMP 声明的老款三星动态照片。
     */
    fun hasSamsungMotionPhotoTail(tailBytes: ByteArray): Boolean =
        indexOfBytes(tailBytes, SAMSUNG_MARKER, startIndex = 0) >= 0

    /** 构造静态导出默认文件名（如 `IMG_001.jpg` → `IMG_001_static.jpg`）。 */
    fun buildStaticFileName(originalName: String): String {
        val dotIndex = originalName.lastIndexOf('.')
        return if (dotIndex > 0) {
            "${originalName.substring(0, dotIndex)}_static${originalName.substring(dotIndex)}"
        } else {
            "${originalName}_static.jpg"
        }
    }

    /** 内存字节数组便捷入口：定位 JPEG 标准 XMP APP1 段。 */
    fun findJpegXmpSegment(bytes: ByteArray): JpegXmpSegment? =
        findJpegXmpSegment(
            fileSize = bytes.size.toLong(),
            readRange = { offset, length ->
                val start = offset.toInt().coerceIn(0, bytes.size)
                val end = (start + length).coerceIn(start, bytes.size)
                bytes.copyOfRange(start, end)
            },
        )

    /**
     * 按 JPEG 段表顺序遍历至 SOS (`0xFF 0xDA`)，定位标准 XMP APP1 段（`http://ns.adobe.com/xap/1.0/\0`）。
     *
     * 用途：
     * 1. 内置相册选择器异步探测动态照片时，仅按段跳过 EXIF/ICC，O(段数) 极速读取 XMP；
     * 2. 静态导出时直接段级原地替换 XMP，完全不经过 `ExifInterface.saveAttributes()`，
     *    避免重写 EXIF APP1 导致厂商私有标签（如小米 `0x9999` XiaomiSettings 徕卡经典/生动信息）丢失。
     */
    fun findJpegXmpSegment(
        fileSize: Long,
        readRange: (offset: Long, length: Int) -> ByteArray,
    ): JpegXmpSegment? {
        if (fileSize < 4L) return null
        val soi = readRange(0L, 2)
        if (soi.size < 2 || soi[0] != 0xFF.toByte() || soi[1] != 0xD8.toByte()) return null

        var offset = 2L
        var segmentsVisited = 0
        while (offset + 2L <= fileSize && segmentsVisited < MAX_JPEG_HEADER_SEGMENTS) {
            segmentsVisited += 1
            // 跳过可能的 0xFF 填充字节
            var markerOffset = offset
            var markerByte = 0
            while (markerOffset < fileSize) {
                val b = readRange(markerOffset, 1)
                if (b.isEmpty()) return null
                val v = b[0].toInt() and 0xFF
                if (v != 0xFF) return null
                // 连续 0xFF 之后跟非 0xFF 即为标记字节
                var nextPos = markerOffset + 1L
                while (nextPos < fileSize) {
                    val nb = readRange(nextPos, 1)
                    if (nb.isEmpty()) return null
                    val nv = nb[0].toInt() and 0xFF
                    if (nv != 0xFF) {
                        markerOffset = nextPos - 1L
                        markerByte = nv
                        break
                    }
                    nextPos += 1L
                }
                break
            }
            if (markerByte == 0) return null
            // 到达扫描数据 (SOS) 或图像结束 (EOI) 即停止
            if (markerByte == 0xDA || markerByte == 0xD9) return null
            // 无长度字段的独立标记（RST0..7, SOI, TEM）
            if (markerByte == 0x01 || markerByte == 0xD8 || markerByte in 0xD0..0xD7) {
                offset = markerOffset + 2L
                continue
            }

            val lenBytes = readRange(markerOffset + 2L, 2)
            if (lenBytes.size < 2) return null
            val segLen = ((lenBytes[0].toInt() and 0xFF) shl 8) or (lenBytes[1].toInt() and 0xFF)
            if (segLen < 2) return null
            val totalLen = 2 + segLen
            if (markerOffset + totalLen > fileSize) return null

            if (markerByte == 0xE1 && segLen >= 2 + XMP_APP1_HEADER.size) {
                val sig = readRange(markerOffset + 4L, XMP_APP1_HEADER.size)
                if (sig.contentEquals(XMP_APP1_HEADER)) {
                    val xmpLen = segLen - 2 - XMP_APP1_HEADER.size
                    val xmpBytes = readRange(markerOffset + 4L + XMP_APP1_HEADER.size, xmpLen)
                    if (xmpBytes.size == xmpLen) {
                        return JpegXmpSegment(
                            segmentStart = markerOffset,
                            segmentTotalLength = totalLen,
                            xmpByteLength = xmpLen,
                            xmp = xmpBytes.decodeToString(),
                        )
                    }
                    return null
                }
            }
            offset = markerOffset + totalLen
        }
        return null
    }

    /**
     * 将清理后的 XMP 打包为标准 JPEG APP1 段字节。
     *
     * 若提供 [targetXmpByteLength]：清理后更短时按 Adobe XMP 规范补空格保持与原段完全等长，
     * 这样文件内所有后续段偏移（如 Ultra HDR MPF `APP2`、厂商私有段）零位移；
     * 清理后反而更长（如原 XMP 含非法 UTF-8 被替换成 3 字节 U+FFFD）则返回 null，
     * 由调用方告警并降级为原样复制，绝不写出会移动后续段偏移的更长段。
     */
    fun buildPatchedXmpApp1Segment(
        cleanedXmp: String,
        targetXmpByteLength: Int? = null,
    ): ByteArray? {
        var xmpBytes = cleanedXmp.encodeToByteArray()
        if (targetXmpByteLength != null) {
            // 清理后反而变长（典型：原 XMP 含非法 UTF-8，decodeToString 替换为 3 字节 U+FFFD）：
            // 无法等长替换，返回 null 让调用方降级告警，绝不能写出移动后续段偏移的更长段。
            if (xmpBytes.size > targetXmpByteLength) return null
            if (xmpBytes.size < targetXmpByteLength) {
                val padCount = targetXmpByteLength - xmpBytes.size
                val padding = " ".repeat(padCount)
                val endPacketIdx = cleanedXmp.lastIndexOf("<?xpacket end=", ignoreCase = true)
                val paddedText = if (endPacketIdx >= 0) {
                    cleanedXmp.substring(0, endPacketIdx) + padding + cleanedXmp.substring(endPacketIdx)
                } else {
                    cleanedXmp + padding
                }
                xmpBytes = paddedText.encodeToByteArray()
            }
        }
        val segLen = 2 + XMP_APP1_HEADER.size + xmpBytes.size
        if (segLen > 0xFFFF) return null

        val out = ByteArray(2 + segLen)
        out[0] = 0xFF.toByte()
        out[1] = 0xE1.toByte()
        out[2] = ((segLen ushr 8) and 0xFF).toByte()
        out[3] = (segLen and 0xFF).toByte()
        XMP_APP1_HEADER.copyInto(out, destinationOffset = 4)
        xmpBytes.copyInto(out, destinationOffset = 4 + XMP_APP1_HEADER.size)
        return out
    }

    /** 内存字节数组便捷入口（供单元测试与小文件调用）。 */
    fun inspectJpeg(bytes: ByteArray, xmp: String?): MotionPhotoStripResult =
        inspectJpeg(
            fileSize = bytes.size.toLong(),
            xmp = xmp,
            readRange = { offset, length ->
                val start = offset.toInt().coerceIn(0, bytes.size)
                val end = (start + length).coerceIn(start, bytes.size)
                bytes.copyOfRange(start, end)
            },
        )

    /**
     * 流式/按区间随机读取解析 JPEG 动态照片，避免整文件读入内存。
     *
     * @param fileSize 原文件总字节数
     * @param xmp 原文件 XMP 字符串（可空）
     * @param readRange 读取 `[offset, offset + length)` 区间的字节（文件尾不足时返回实际可读长度）
     * @param scanChunkBytes 三星标记分块扫描步长（默认 64 KiB，测试可覆盖）
     */
    fun inspectJpeg(
        fileSize: Long,
        xmp: String?,
        readRange: (offset: Long, length: Int) -> ByteArray,
        scanChunkBytes: Int = DEFAULT_SCAN_CHUNK_BYTES,
    ): MotionPhotoStripResult {
        if (fileSize < 4L) return MotionPhotoStripResult.NotJpeg
        val header = readRange(0L, 2)
        if (header.size < 2 || header[0] != 0xFF.toByte() || header[1] != 0xD8.toByte()) {
            return MotionPhotoStripResult.NotJpeg
        }

        // 1. Google Motion Photo v2: Container:Directory -> Item:Semantic="MotionPhoto", Item:Length
        val v2Length = parseMotionPhotoV2Length(xmp)
        if (v2Length != null) {
            val videoStart = fileSize - v2Length
            val staticEnd = validateMp4AndFindJpegEnd(fileSize, videoStart, readRange)
            if (staticEnd != null) {
                return MotionPhotoStripResult.Stripped(
                    staticJpegLength = staticEnd,
                    format = MotionPhotoFormat.GOOGLE_MOTION_PHOTO_V2,
                )
            }
        }

        // 2. Google MicroVideo v1: GCamera:MicroVideoOffset
        val v1Offset = parseMicroVideoV1Offset(xmp)
        if (v1Offset != null) {
            val videoStart = fileSize - v1Offset
            val staticEnd = validateMp4AndFindJpegEnd(fileSize, videoStart, readRange)
            if (staticEnd != null) {
                return MotionPhotoStripResult.Stripped(
                    staticJpegLength = staticEnd,
                    format = MotionPhotoFormat.GOOGLE_MICRO_VIDEO_V1,
                )
            }
        }

        // 3. Samsung Motion Photo: [JPEG EOI][MotionPhoto_Data][MP4][optional SEFT]
        val samsungScan = scanSamsungMotionPhoto(fileSize, readRange, scanChunkBytes)
        if (samsungScan.validCutOffset != null) {
            return MotionPhotoStripResult.Stripped(
                staticJpegLength = samsungScan.validCutOffset,
                format = MotionPhotoFormat.SAMSUNG_MOTION_PHOTO,
            )
        }

        val hasAnyMarker = hasMotionPhotoXmp(xmp) || samsungScan.sawMarker
        return if (hasAnyMarker) {
            MotionPhotoStripResult.InvalidPayload
        } else {
            MotionPhotoStripResult.NotMotionPhoto
        }
    }

    /**
     * 清理 XMP 中的动态照片标记：
     * - 移除 `Container:Directory` 中 `Semantic="MotionPhoto"` 的 `<rdf:li>` 条目（兼容成对标签与自闭合写法）；
     * - 若容器目录中已无除 `Primary` 外的其他辅助项（例如无 `GainMap`），一并移除空目录；
     * - 移除 `MotionPhoto*` / `MicroVideo*` 顶层属性与元素。
     */
    fun cleanMotionPhotoXmp(xmp: String): XmpCleanResult {
        if (xmp.isBlank()) return XmpCleanResult(xmp, emptySet())
        var text = xmp

        // 1. 删除 Container:Directory 中 Semantic="MotionPhoto" 的 <rdf:li .../> 与 <rdf:li>...</rdf:li>
        val rdfLiRegex = Regex(
            """<rdf:li\b[^>]*/>|<rdf:li\b[^>]*>.*?</rdf:li\s*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        text = rdfLiRegex.replace(text) { match ->
            val block = match.value
            if (isMotionPhotoSemanticBlock(block)) "" else block
        }
        // 与 parseMotionPhotoV2Length 兜底对齐：清理未包裹在 rdf:li 内的自闭合 <Container:Item .../>
        val bareItemRegex = Regex(
            """<(?:[A-Za-z0-9_.-]+:)?Item\b[^>]*/>""",
            RegexOption.IGNORE_CASE,
        )
        text = bareItemRegex.replace(text) { match ->
            val tag = match.value
            if (isMotionPhotoSemanticBlock(tag)) "" else tag
        }

        // 2. 若 Container:Directory 里不再包含 GainMap 等其他辅助项，整块删除目录避免残留孤立 Primary
        val directoryRegex = Regex(
            """<((?:[A-Za-z0-9_.-]+:)?Directory)(?:\s[^>]*)?>.*?</\1\s*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        text = directoryRegex.replace(text) { match ->
            val block = match.value
            if (hasNonPrimarySemantic(block)) block else ""
        }

        // 3. 清理 GCamera MotionPhoto / MicroVideo 属性与元素
        val cleaned = XmpCleaner.clean(text, MOTION_PHOTO_XMP_PROPERTIES)
        val unresolved = cleaned.unresolved.toMutableSet()
        if (isMotionPhotoSemanticBlock(cleaned.xmp)) {
            unresolved += "MotionPhoto"
        }
        return XmpCleanResult(cleaned.xmp, unresolved)
    }

    private data class SamsungScanOutcome(
        val validCutOffset: Long? = null,
        val sawMarker: Boolean = false,
    )

    private fun scanSamsungMotionPhoto(
        fileSize: Long,
        readRange: (offset: Long, length: Int) -> ByteArray,
        scanChunkBytes: Int,
    ): SamsungScanOutcome {
        val markerLen = SAMSUNG_MARKER.size
        // 重叠区需要覆盖：前 2 字节 EOI + marker + 后 8 字节 MP4 ftyp 头
        val overlap = 2 + markerLen + 8
        val chunkSize = maxOf(scanChunkBytes, overlap * 2)
        var offset = 0L
        var sawMarker = false

        while (offset < fileSize) {
            val toRead = minOf(chunkSize.toLong(), fileSize - offset).toInt()
            val chunk = readRange(offset, toRead)
            if (chunk.isEmpty()) break

            var localSearch = if (offset == 0L) 2 else 0
            while (localSearch < chunk.size) {
                val localIdx = indexOfBytes(chunk, SAMSUNG_MARKER, localSearch)
                if (localIdx < 0) break
                sawMarker = true
                val absMarkerPos = offset + localIdx
                val hasEoiBefore = localIdx >= 2 &&
                    chunk[localIdx - 2] == 0xFF.toByte() &&
                    chunk[localIdx - 1] == 0xD9.toByte()
                val mp4Start = absMarkerPos + markerLen
                if (hasEoiBefore && mp4Start + 8L <= fileSize) {
                    val mp4Header = if (localIdx + markerLen + 8 <= chunk.size) {
                        chunk.copyOfRange(localIdx + markerLen, localIdx + markerLen + 8)
                    } else {
                        readRange(mp4Start, 8)
                    }
                    if (hasValidMp4Header(mp4Header, 0, fileSize - mp4Start)) {
                        return SamsungScanOutcome(validCutOffset = absMarkerPos, sawMarker = true)
                    }
                }
                localSearch = localIdx + 1
            }

            if (offset + chunk.size >= fileSize) break
            offset += (chunk.size - overlap).coerceAtLeast(1)
        }
        return SamsungScanOutcome(validCutOffset = null, sawMarker = sawMarker)
    }

    private fun parseMotionPhotoV2Length(xmp: String?): Long? {
        if (xmp.isNullOrBlank()) return null

        // 在每个 <rdf:li .../> 或 <rdf:li>...</rdf:li> 块内匹配 Semantic="MotionPhoto" 与对应的 Length
        val rdfLiRegex = Regex(
            """<rdf:li\b[^>]*/>|<rdf:li\b[^>]*>.*?</rdf:li\s*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (match in rdfLiRegex.findAll(xmp)) {
            val block = match.value
            if (!isMotionPhotoSemanticBlock(block)) continue
            val attrLength = Regex(
                """(?:[A-Za-z0-9_.-]+:)?Length\s*=\s*["'](\d+)["']""",
                RegexOption.IGNORE_CASE,
            ).find(block)?.groupValues?.get(1)?.toLongOrNull()
            if (attrLength != null && attrLength > 0L) return attrLength

            val elemLength = Regex(
                """<(?:[A-Za-z0-9_.-]+:)?Length(?:\s[^>]*)?>\s*(\d+)\s*</(?:[A-Za-z0-9_.-]+:)?Length\s*>""",
                RegexOption.IGNORE_CASE,
            ).find(block)?.groupValues?.get(1)?.toLongOrNull()
            if (elemLength != null && elemLength > 0L) return elemLength
        }

        // 兜底：部分厂商直接用自闭合 <Container:Item .../> 未包在 rdf:li 内
        val itemRegex = Regex(
            """<(?:[A-Za-z0-9_.-]+:)?Item\b[^>]*/>""",
            RegexOption.IGNORE_CASE,
        )
        for (match in itemRegex.findAll(xmp)) {
            val tag = match.value
            if (!isMotionPhotoSemanticBlock(tag)) continue
            val attrLength = Regex(
                """(?:[A-Za-z0-9_.-]+:)?Length\s*=\s*["'](\d+)["']""",
                RegexOption.IGNORE_CASE,
            ).find(tag)?.groupValues?.get(1)?.toLongOrNull()
            if (attrLength != null && attrLength > 0L) return attrLength
        }
        return null
    }

    private fun parseMicroVideoV1Offset(xmp: String?): Long? {
        if (xmp.isNullOrBlank()) return null
        val attr = Regex(
            """(?:[A-Za-z0-9_.-]+:)?MicroVideoOffset\s*=\s*["'](\d+)["']""",
            RegexOption.IGNORE_CASE,
        ).find(xmp)?.groupValues?.get(1)?.toLongOrNull()
        if (attr != null && attr > 0L) return attr

        return Regex(
            """<(?:[A-Za-z0-9_.-]+:)?MicroVideoOffset(?:\s[^>]*)?>\s*(\d+)\s*</(?:[A-Za-z0-9_.-]+:)?MicroVideoOffset\s*>""",
            RegexOption.IGNORE_CASE,
        ).find(xmp)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
    }

    /**
     * 校验 [videoStart] 处为合法 MP4 `ftyp` 盒头，且其前面紧邻 JPEG EOI（允许少量零填充）。
     * 仅读取 [videoStart] 前后最多 74 字节，不加载整张图片。
     */
    private fun validateMp4AndFindJpegEnd(
        fileSize: Long,
        videoStart: Long,
        readRange: (offset: Long, length: Int) -> ByteArray,
    ): Long? {
        if (videoStart < 4L || videoStart + 8L > fileSize) return null
        val mp4Header = readRange(videoStart, 8)
        if (!hasValidMp4Header(mp4Header, 0, fileSize - videoStart)) return null

        val lookback = minOf(videoStart, (MAX_PADDING_BEFORE_MP4 + 2).toLong()).toInt()
        val windowStart = videoStart - lookback
        val tail = readRange(windowStart, lookback)
        if (tail.size < lookback) return null

        // 允许静态图与 MP4 之间存在少量 0x00 对齐填充（规范 Item:Padding）
        var localEnd = tail.size
        val minLocalEnd = (tail.size - MAX_PADDING_BEFORE_MP4).coerceAtLeast(2)
        while (localEnd > minLocalEnd && tail[localEnd - 1] == 0.toByte()) {
            localEnd -= 1
        }
        if (localEnd >= 2 && tail[localEnd - 2] == 0xFF.toByte() && tail[localEnd - 1] == 0xD9.toByte()) {
            return windowStart + localEnd
        }
        return null
    }

    /** 检查 [bytes] 的 [offset] 处是否指向合法 ISO BMFF `ftyp` 盒（大端长度 >= 8 且类型字节为 `ftyp`）。 */
    internal fun hasValidMp4Header(
        bytes: ByteArray,
        offset: Int,
        remainingInFile: Long = (bytes.size - offset).toLong(),
    ): Boolean {
        if (offset < 0 || offset + 8 > bytes.size || remainingInFile < 8L) return false
        val boxSize = ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
        val validSize = boxSize == 0L || boxSize == 1L || (boxSize in 8L..remainingInFile)
        if (!validSize) return false
        return bytes[offset + 4] == 'f'.code.toByte() &&
            bytes[offset + 5] == 't'.code.toByte() &&
            bytes[offset + 6] == 'y'.code.toByte() &&
            bytes[offset + 7] == 'p'.code.toByte()
    }

    private fun isMotionPhotoSemanticBlock(block: String): Boolean {
        val attrMatch = Regex(
            """(?:[A-Za-z0-9_.-]+:)?Semantic\s*=\s*["']MotionPhoto["']""",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(block)
        if (attrMatch) return true
        return Regex(
            """<(?:[A-Za-z0-9_.-]+:)?Semantic(?:\s[^>]*)?>\s*MotionPhoto\s*</(?:[A-Za-z0-9_.-]+:)?Semantic\s*>""",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(block)
    }

    private fun hasNonPrimarySemantic(block: String): Boolean {
        val attrValues = Regex(
            """(?:[A-Za-z0-9_.-]+:)?Semantic\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        ).findAll(block).map { it.groupValues[1].trim() }
        val elemValues = Regex(
            """<(?:[A-Za-z0-9_.-]+:)?Semantic(?:\s[^>]*)?>\s*([^<]+?)\s*</(?:[A-Za-z0-9_.-]+:)?Semantic\s*>""",
            RegexOption.IGNORE_CASE,
        ).findAll(block).map { it.groupValues[1].trim() }
        return (attrValues + elemValues).any { value ->
            value.isNotEmpty() && !value.equals("Primary", ignoreCase = true)
        }
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, startIndex: Int): Int {
        if (needle.isEmpty() || startIndex < 0 || haystack.size < needle.size) return -1
        val limit = haystack.size - needle.size
        outer@ for (i in startIndex..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
