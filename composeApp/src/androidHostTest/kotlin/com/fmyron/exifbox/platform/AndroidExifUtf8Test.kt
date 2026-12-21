package com.fmyron.exifbox.platform

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AndroidExifUtf8Test {

    private val gb18030: Charset = Charset.forName("GB18030")

    @Test
    fun decodesUtf8ChineseBytesAndTrimsTrailingNulls() {
        val raw = ("张三 / 摄影师\u0000\u0000").toByteArray(Charsets.UTF_8)
        assertEquals("张三 / 摄影师", AndroidExifRepository.decodeExifTextBytes(raw))
        assertNull(AndroidExifRepository.decodeExifTextBytes(byteArrayOf(0, 0)))
        assertNull(AndroidExifRepository.decodeExifTextBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
        assertNull(AndroidExifRepository.decodeExifTextBytes(null))
    }

    @Test
    fun decodesGbkTextWrittenByDomesticApps() {
        // 国产相机 / 修图 App 常见把中文写成 GBK，严格 UTF-8 解码会失败
        val gbkBytes = "摄影师张三".toByteArray(gb18030)
        assertEquals("摄影师张三", AndroidExifRepository.decodeExifTextBytes(gbkBytes))
    }

    @Test
    fun decodesUtf16WithBomAndWithout() {
        val littleEndianWithBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "摄影师".toByteArray(Charsets.UTF_16LE)
        assertEquals("摄影师", AndroidExifRepository.decodeExifTextBytes(littleEndianWithBom))

        val bigEndianWithBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            "摄影师".toByteArray(Charsets.UTF_16BE)
        assertEquals("摄影师", AndroidExifRepository.decodeExifTextBytes(bigEndianWithBom))

        // 无 BOM 且全是 ASCII：靠零字节分布判断端序
        val asciiLittleEndian = "Camera".toByteArray(Charsets.UTF_16LE)
        assertEquals("Camera", AndroidExifRepository.decodeExifTextBytes(asciiLittleEndian))
    }

    @Test
    fun stripsUserCommentCharsetHeaderBeforeDecoding() {
        val asciiHeader = "ASCII\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals(
            "张三",
            AndroidExifRepository.decodeUserCommentBytes(asciiHeader + "张三".toByteArray(Charsets.UTF_8)),
        )
        val unicodeHeader = "UNICODE\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals(
            "张三",
            AndroidExifRepository.decodeUserCommentBytes(unicodeHeader + "张三".toByteArray(Charsets.UTF_16LE)),
        )
        assertEquals("张三", AndroidExifRepository.decodeUserCommentBytes("张三".toByteArray(gb18030)))
    }

    @Test
    fun exifInterfaceReflectionTargetsExistOnClasspath() {
        val attrClass = Class.forName(
            "androidx.exifinterface.media.ExifInterface\$ExifAttribute",
            false,
            javaClass.classLoader,
        )
        val ctor = attrClass.getDeclaredConstructor(
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            ByteArray::class.java,
        )
        assertNotNull(ctor)

        val exifClass = Class.forName(
            "androidx.exifinterface.media.ExifInterface",
            false,
            javaClass.classLoader,
        )
        assertNotNull(exifClass.getDeclaredField("mAttributes"))
        assertNotNull(exifClass.getDeclaredField("mXmpFromSeparateMarker"))
    }

    @Test
    fun decodesShortAsciiWithTrailingNulWithoutUtf16Misdetection() {
        for (value in listOf("Canon", "Nikon", "Apple", "Bob", "Sony")) {
            val bytes = (value + "\u0000").toByteArray(Charsets.US_ASCII)
            assertEquals(value, AndroidExifRepository.decodeExifTextBytes(bytes))
        }
    }
}
