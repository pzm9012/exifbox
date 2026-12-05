package com.fmyron.exifbox.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AndroidExifUtf8Test {

    @Test
    fun decodesUtf8ChineseBytesAndTrimsTrailingNulls() {
        val raw = ("张三 / 摄影师\u0000\u0000").toByteArray(Charsets.UTF_8)
        assertEquals("张三 / 摄影师", AndroidExifRepository.decodeUtf8ExifBytes(raw))
        assertNull(AndroidExifRepository.decodeUtf8ExifBytes(byteArrayOf(0, 0)))
        assertNull(AndroidExifRepository.decodeUtf8ExifBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
        assertNull(AndroidExifRepository.decodeUtf8ExifBytes(null))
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
    }
}
