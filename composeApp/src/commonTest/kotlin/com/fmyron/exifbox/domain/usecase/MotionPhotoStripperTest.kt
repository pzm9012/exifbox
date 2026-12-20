package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MotionPhotoStripperTest {

    private fun fakeJpeg(payloadSize: Int = 32): ByteArray {
        val out = ByteArray(payloadSize + 4)
        out[0] = 0xFF.toByte()
        out[1] = 0xD8.toByte()
        for (i in 2 until payloadSize + 2) {
            out[i] = (i and 0x7F).toByte()
        }
        out[payloadSize + 2] = 0xFF.toByte()
        out[payloadSize + 3] = 0xD9.toByte()
        return out
    }

    private fun fakeMp4(totalSize: Int = 64): ByteArray {
        val out = ByteArray(totalSize)
        // ftyp box size = 24
        out[0] = 0x00
        out[1] = 0x00
        out[2] = 0x00
        out[3] = 0x18
        out[4] = 'f'.code.toByte()
        out[5] = 't'.code.toByte()
        out[6] = 'y'.code.toByte()
        out[7] = 'p'.code.toByte()
        out[8] = 'm'.code.toByte()
        out[9] = 'p'.code.toByte()
        out[10] = '4'.code.toByte()
        out[11] = '2'.code.toByte()
        return out
    }

    @Test
    fun stripsGoogleMotionPhotoV2AttributeFormatAndCleansXmp() {
        val jpeg = fakeJpeg(48)
        val mp4 = fakeMp4(80)
        val combined = jpeg + mp4
        val xmp = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    xmlns:Container="http://ns.google.com/photos/1.0/container/"
                    xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                    GCamera:MotionPhoto="1"
                    GCamera:MotionPhotoVersion="1"
                    GCamera:MotionPhotoPresentationTimestampUs="500000"
                    xmp:CreatorTool="Pixel Camera">
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="${mp4.size}"/>
                      </rdf:li>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        assertTrue(MotionPhotoStripper.hasMotionPhotoXmp(xmp))
        val result = MotionPhotoStripper.inspectJpeg(combined, xmp)
        val stripped = assertIs<MotionPhotoStripResult.Stripped>(result)
        assertEquals(MotionPhotoFormat.GOOGLE_MOTION_PHOTO_V2, stripped.format)
        assertEquals(jpeg.size.toLong(), stripped.staticJpegLength)
        assertContentEquals(jpeg, combined.copyOfRange(0, stripped.staticJpegLength.toInt()))

        val cleanedXmp = MotionPhotoStripper.cleanMotionPhotoXmp(xmp)
        assertTrue(cleanedXmp.unresolved.isEmpty())
        assertFalse(cleanedXmp.xmp.contains("MotionPhoto"))
        assertFalse(cleanedXmp.xmp.contains("Container:Directory"))
        assertTrue(cleanedXmp.xmp.contains("""xmp:CreatorTool="Pixel Camera""""))
    }

    @Test
    fun preservesUltraHdrGainMapWhenStrippingMotionPhotoV2() {
        val primaryJpeg = fakeJpeg(40)
        val gainMapJpeg = fakeJpeg(24)
        val mp4 = fakeMp4(96)
        val combined = primaryJpeg + gainMapJpeg + mp4
        val xmp = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description GCamera:MotionPhoto="1" GCamera:MotionPhotoVersion="1" hdrgm:Version="1.0">
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Semantic="Primary" Item:Mime="image/jpeg"/>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Semantic="GainMap" Item:Mime="image/jpeg" Item:Length="${gainMapJpeg.size}"/>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="${mp4.size}"/>
                      </rdf:li>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        val result = MotionPhotoStripper.inspectJpeg(combined, xmp)
        val stripped = assertIs<MotionPhotoStripResult.Stripped>(result)
        assertEquals(MotionPhotoFormat.GOOGLE_MOTION_PHOTO_V2, stripped.format)
        // 关键：必须保留 Primary + GainMap 两段 JPEG，仅剥离末尾 MP4
        assertEquals((primaryJpeg.size + gainMapJpeg.size).toLong(), stripped.staticJpegLength)
        assertContentEquals(primaryJpeg + gainMapJpeg, combined.copyOfRange(0, stripped.staticJpegLength.toInt()))

        val cleanedXmp = MotionPhotoStripper.cleanMotionPhotoXmp(xmp)
        assertTrue(cleanedXmp.unresolved.isEmpty())
        assertFalse(cleanedXmp.xmp.contains("MotionPhoto"))
        // GainMap 条目与容器目录必须完整保留
        assertTrue(cleanedXmp.xmp.contains("""Item:Semantic="GainMap""""))
        assertTrue(cleanedXmp.xmp.contains("Container:Directory"))
        assertTrue(cleanedXmp.xmp.contains("""hdrgm:Version="1.0""""))
    }

    @Test
    fun cleansSelfClosingRdfLiMotionPhotoEntry() {
        val xmp = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description GCamera:MotionPhoto="1">
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li Item:Semantic="Primary" Item:Mime="image/jpeg"/>
                      <rdf:li Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="12345"/>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        val cleaned = MotionPhotoStripper.cleanMotionPhotoXmp(xmp)
        assertTrue(cleaned.unresolved.isEmpty())
        assertFalse(cleaned.xmp.contains("MotionPhoto"))
        assertFalse(cleaned.xmp.contains("Container:Directory"))

        val bareXmp = """
            <rdf:Description GCamera:MotionPhoto="1">
              <Container:Item Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="12345"/>
            </rdf:Description>
        """.trimIndent()
        val cleanedBare = MotionPhotoStripper.cleanMotionPhotoXmp(bareXmp)
        assertTrue(cleanedBare.unresolved.isEmpty())
        assertFalse(cleanedBare.xmp.contains("MotionPhoto"))
    }

    @Test
    fun stripsGoogleMicroVideoV1AndCleansXmp() {
        val jpeg = fakeJpeg(36)
        val mp4 = fakeMp4(72)
        val combined = jpeg + mp4
        val xmp = """
            <rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoVersion="1"
                GCamera:MicroVideoOffset="${mp4.size}" GCamera:MicroVideoPresentationTimestampUs="123456"
                tiff:Make="Google"/>
        """.trimIndent()

        assertTrue(MotionPhotoStripper.hasMotionPhotoXmp(xmp))
        val result = MotionPhotoStripper.inspectJpeg(combined, xmp)
        val stripped = assertIs<MotionPhotoStripResult.Stripped>(result)
        assertEquals(MotionPhotoFormat.GOOGLE_MICRO_VIDEO_V1, stripped.format)
        assertEquals(jpeg.size.toLong(), stripped.staticJpegLength)

        val cleanedXmp = MotionPhotoStripper.cleanMotionPhotoXmp(xmp)
        assertTrue(cleanedXmp.unresolved.isEmpty())
        assertFalse(cleanedXmp.xmp.contains("MicroVideo"))
        assertTrue(cleanedXmp.xmp.contains("""tiff:Make="Google""""))
    }

    @Test
    fun stripsSamsungMotionPhotoAcrossChunkBoundary() {
        val jpeg = fakeJpeg(96)
        val marker = "MotionPhoto_Data".encodeToByteArray()
        val mp4 = fakeMp4(64)
        val seftFooter = "SEFH\u0000\u0000MotionPhoto_DataSEFT".encodeToByteArray()
        val combined = jpeg + marker + mp4 + seftFooter

        assertTrue(MotionPhotoStripper.hasSamsungMotionPhotoTail(seftFooter))
        // 使用极小分块步长强制让 marker 跨块，验证重叠扫描无遗漏
        val result = MotionPhotoStripper.inspectJpeg(
            fileSize = combined.size.toLong(),
            xmp = null,
            readRange = { offset, length ->
                val start = offset.toInt().coerceIn(0, combined.size)
                val end = (start + length).coerceIn(start, combined.size)
                combined.copyOfRange(start, end)
            },
            scanChunkBytes = 64,
        )
        val stripped = assertIs<MotionPhotoStripResult.Stripped>(result)
        assertEquals(MotionPhotoFormat.SAMSUNG_MOTION_PHOTO, stripped.format)
        assertEquals(jpeg.size.toLong(), stripped.staticJpegLength)
        assertContentEquals(jpeg, combined.copyOfRange(0, stripped.staticJpegLength.toInt()))
    }

    @Test
    fun stripsModernSamsungMotionPhotoWithContainerDirectoryAndSeftTrailer() {
        val jpeg = fakeJpeg(48)
        val mp4 = fakeMp4(64)
        val seftFooter = "SEFH\u0000\u0000MotionPhoto_DataSEFT".encodeToByteArray()
        val combined = jpeg + mp4 + seftFooter
        val xmp = """
            <rdf:Description GCamera:MotionPhoto="1">
              <Container:Directory>
                <rdf:Seq>
                  <rdf:li rdf:parseType="Resource">
                    <Container:Item Item:Semantic="Primary" Item:Mime="image/jpeg"/>
                  </rdf:li>
                  <rdf:li rdf:parseType="Resource">
                    <Container:Item Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="${mp4.size + seftFooter.size}"/>
                  </rdf:li>
                </rdf:Seq>
              </Container:Directory>
            </rdf:Description>
        """.trimIndent()

        val result = MotionPhotoStripper.inspectJpeg(combined, xmp)
        val stripped = assertIs<MotionPhotoStripResult.Stripped>(result)
        assertEquals(MotionPhotoFormat.GOOGLE_MOTION_PHOTO_V2, stripped.format)
        assertEquals(jpeg.size.toLong(), stripped.staticJpegLength)
    }

    @Test
    fun ignoresDisabledMotionPhotoZeroFlagsInXmp() {
        val normalJpeg = fakeJpeg(40)
        val disabledXmp = """<rdf:Description GCamera:MotionPhoto="0" GCamera:MicroVideo="0"/>"""

        assertFalse(MotionPhotoStripper.hasMotionPhotoXmp(disabledXmp))
        assertIs<MotionPhotoStripResult.NotMotionPhoto>(
            MotionPhotoStripper.inspectJpeg(normalJpeg, disabledXmp),
        )
    }

    @Test
    fun rejectsCorruptedOffsetWithoutValidMp4Header() {
        val jpeg = fakeJpeg(40)
        val garbage = ByteArray(64) { 0x42 }
        val combined = jpeg + garbage
        val xmp = """<rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoOffset="${garbage.size}"/>"""

        val result = MotionPhotoStripper.inspectJpeg(combined, xmp)
        assertIs<MotionPhotoStripResult.InvalidPayload>(result)
    }

    @Test
    fun distinguishesNormalJpegAndNonJpeg() {
        val normalJpeg = fakeJpeg(32)
        assertIs<MotionPhotoStripResult.NotMotionPhoto>(MotionPhotoStripper.inspectJpeg(normalJpeg, null))

        val fakeHeic = byteArrayOf(0x00, 0x00, 0x00, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertIs<MotionPhotoStripResult.NotJpeg>(MotionPhotoStripper.inspectJpeg(fakeHeic, null))
    }

    @Test
    fun findsAndPatchesJpegXmpApp1WithoutTouchingVendorExifOrShiftingOffsets() {
        // 模拟小米徕卡照片：EXIF APP1 含 0x9999 XiaomiSettings 私有数据 + XMP APP1 + APP2 MPF + SOS 图像流 + EOI
        val fakeXiaomiExifPayload = "Exif\u0000\u0000MM\u0000*{\"leica\":\"authentic\",\"0x9999\":\"XiaomiSettings\"}".encodeToByteArray()
        val exifApp1 = jpegSegment(0xE1, fakeXiaomiExifPayload)

        val xmpText = """<?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?><x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description GCamera:MotionPhoto="1" GCamera:MotionPhotoVersion="1"><Container:Directory><rdf:Seq><rdf:li Container:Item="Primary" Item:Semantic="Primary" Item:Mime="image/jpeg"/><rdf:li Container:Item="MotionPhoto" Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="64"/></rdf:Seq></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end="w"?>"""
        val xmpApp1Header = "http://ns.adobe.com/xap/1.0/\u0000".encodeToByteArray()
        val xmpApp1 = jpegSegment(0xE1, xmpApp1Header + xmpText.encodeToByteArray())

        val fakeMpfApp2 = jpegSegment(0xE2, "MPF\u0000\u0001\u0002\u0003\u0004".encodeToByteArray())
        val scanAndEoi = byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x11, 0x22, 0xFF.toByte(), 0xD9.toByte())
        val mp4 = fakeMp4(64)

        val fullMotionJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) +
            exifApp1 + xmpApp1 + fakeMpfApp2 + scanAndEoi + mp4

        val found = MotionPhotoStripper.findJpegXmpSegment(fullMotionJpeg)
        assertTrue(found != null)
        assertEquals(2L + exifApp1.size, found.segmentStart)
        assertEquals(xmpApp1.size, found.segmentTotalLength)
        assertTrue(MotionPhotoStripper.hasMotionPhotoXmp(found.xmp))

        val cleaned = MotionPhotoStripper.cleanMotionPhotoXmp(found.xmp)
        assertTrue(cleaned.unresolved.isEmpty())
        val patchedSeg = MotionPhotoStripper.buildPatchedXmpApp1Segment(
            cleanedXmp = cleaned.xmp,
            targetXmpByteLength = found.xmpByteLength,
        )
        assertTrue(patchedSeg != null)
        // 等长替换：后续 APP2 MPF 与图像流偏移零位移
        assertEquals(xmpApp1.size, patchedSeg.size)

        // 拼出最终静态图：EXIF APP1 与 APP2 MPF 逐字节原封不动保留
        val staticEnd = (fullMotionJpeg.size - mp4.size)
        val output = fullMotionJpeg.copyOfRange(0, found.segmentStart.toInt()) +
            patchedSeg +
            fullMotionJpeg.copyOfRange(found.segmentStart.toInt() + found.segmentTotalLength, staticEnd)

        assertEquals(staticEnd, output.size)
        // 校验小米 EXIF APP1 段逐字节未改动
        assertTrue(
            output.copyOfRange(2, 2 + exifApp1.size).contentEquals(exifApp1),
            "EXIF APP1 (含小米 0x9999 徕卡信息) 必须逐字节保留",
        )
        // 校验重新解析输出文件的 XMP：不再是动态照片，且仍符合 <?xpacket end="w"?> 结尾
        val reRead = MotionPhotoStripper.findJpegXmpSegment(output)
        assertTrue(reRead != null)
        assertFalse(MotionPhotoStripper.hasMotionPhotoXmp(reRead.xmp))
        assertTrue(reRead.xmp.trimEnd().endsWith("""<?xpacket end="w"?>"""))
    }

    @Test
    fun rejectsPatchedXmpSegmentWhenCleanedTextWouldGrowBeyondOriginalLength() {
        val cleaned = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF><!-- 中文注释 --></rdf:RDF></x:xmpmeta>"""
        val targetByteLength = cleaned.encodeToByteArray().size - 1
        assertNull(
            MotionPhotoStripper.buildPatchedXmpApp1Segment(
                cleanedXmp = cleaned,
                targetXmpByteLength = targetByteLength,
            ),
        )
    }

    private fun jpegSegment(marker: Int, payload: ByteArray): ByteArray {
        val segLen = payload.size + 2
        return byteArrayOf(
            0xFF.toByte(),
            marker.toByte(),
            ((segLen ushr 8) and 0xFF).toByte(),
            (segLen and 0xFF).toByte(),
        ) + payload
    }

    @Test
    fun buildsStaticFileName() {
        assertEquals("IMG_20261216_static.jpg", MotionPhotoStripper.buildStaticFileName("IMG_20261216.jpg"))
        assertEquals("photo_static.jpg", MotionPhotoStripper.buildStaticFileName("photo"))
    }
}
