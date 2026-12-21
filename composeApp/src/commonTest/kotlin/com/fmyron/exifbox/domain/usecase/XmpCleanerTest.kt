package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * XMP 副本清理：只删指定属性，留下别的字段；删不掉的形态必须能被识别成「可能残留」。
 */
class XmpCleanerTest {

    @Test
    fun removesAttributeStyleCopiesAndKeepsOtherProperties() {
        val xmp = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF
              xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
            <rdf:Description rdf:about=""
              xmlns:exif="http://ns.adobe.com/exif/1.0/"
              xmlns:tiff="http://ns.adobe.com/tiff/1.0/"
              xmlns:xmp="http://ns.adobe.com/xap/1.0/"
              exif:GPSLatitude="39,54.5N"
              exif:GPSLongitude="116,23.3E"
              exif:GPSAltitude="43,0"
              tiff:Make="Canon"
              xmp:CreatorTool="Lightroom 14.0"
              exif:DateTimeOriginal="2026:05:01 12:00:00"/>
            </rdf:RDF></x:xmpmeta>
        """.trimIndent()

        val location = XmpCleaner.clean(xmp, XmpCleanCatalog.LOCATION)
        assertFalse(location.xmp.contains("GPSLatitude"))
        assertFalse(location.xmp.contains("GPSLongitude"))
        assertFalse(location.xmp.contains("GPSAltitude"))
        assertTrue(location.xmp.contains("tiff:Make=\"Canon\""))
        assertTrue(location.xmp.contains("xmp:CreatorTool=\"Lightroom 14.0\""))
        assertTrue(location.xmp.contains("exif:DateTimeOriginal"))
        assertTrue(location.unresolved.isEmpty())

        val deviceAndTime = XmpCleaner.clean(xmp, XmpCleanCatalog.DEVICE + XmpCleanCatalog.TIME)
        assertFalse(deviceAndTime.xmp.contains("tiff:Make"))
        assertFalse(deviceAndTime.xmp.contains("xmp:CreatorTool"))
        assertFalse(deviceAndTime.xmp.contains("DateTimeOriginal"))
        // 位置不在本次清理范围，必须原样保留
        assertTrue(deviceAndTime.xmp.contains("GPSLatitude"))
        assertTrue(deviceAndTime.unresolved.isEmpty())
    }

    @Test
    fun removesElementStyleCopiesIncludingRdfContainers() {
        val xmp = """
            <rdf:Description xmlns:exif="http://ns.adobe.com/exif/1.0/"
              xmlns:tiff="http://ns.adobe.com/tiff/1.0/"
              xmlns:dc="http://purl.org/dc/elements/1.1/">
            <exif:GPSLatitude><rdf:Seq><rdf:li>39,54.5N</rdf:li></rdf:Seq></exif:GPSLatitude>
            <tiff:Make>Canon</tiff:Make>
            <dc:creator><rdf:Seq><rdf:li>Alice</rdf:li></rdf:Seq></dc:creator>
            <exif:GPSAltitude/>
            </rdf:Description>
        """.trimIndent()

        val cleared = XmpCleaner.clean(xmp, XmpCleanCatalog.LOCATION + setOf("Creator"))
        assertFalse(cleared.xmp.contains("GPSLatitude"))
        assertFalse(cleared.xmp.contains("GPSAltitude"))
        assertFalse(cleared.xmp.contains("dc:creator"))
        assertTrue(cleared.xmp.contains("tiff:Make>Canon"))
        assertTrue(cleared.unresolved.isEmpty())
    }

    @Test
    fun reportsUnresolvedWhenStructureCannotBeRemoved() {
        // 缺闭合标签的畸形 XMP：定点删除匹配不到，但仍能按标签名发现残留
        val malformed = """<rdf:Description><exif:GPSLatitude>39,54.5N</rdf:Description>"""
        val result = XmpCleaner.clean(malformed, XmpCleanCatalog.LOCATION)
        assertEquals(malformed, result.xmp)
        assertEquals(setOf("GPSLatitude"), result.unresolved)
    }

    @Test
    fun keepsTextUntouchedWhenPropertyIsAbsent() {
        val xmp = """<rdf:Description tiff:Make="Canon"><tiff:Model>EOS R5</tiff:Model></rdf:Description>"""
        val result = XmpCleaner.clean(xmp, setOf("GPSLatitude", "CreatorTool"))
        assertEquals(xmp, result.xmp)
        assertTrue(result.unresolved.isEmpty())
        assertFalse(XmpCleaner.hasProperty(xmp, "GPSLatitude"))
    }

    @Test
    fun cleansPropertyNamesOutsideCatalogViaFallbackPatterns() {
        // 表外名字不走上游预编译 Map，但必须仍保持原有的属性/元素定点清理能力
        val xmp = """
            <rdf:Description xmlns:exif="http://ns.adobe.com/exif/1.0/"
              exif:CustomField="value">
            <exif:AnotherField>text</exif:AnotherField>
            </rdf:Description>
        """.trimIndent()
        val result = XmpCleaner.clean(xmp, setOf("CustomField", "AnotherField"))
        assertFalse(result.xmp.contains("CustomField"))
        assertFalse(result.xmp.contains("AnotherField"))
        assertTrue(result.xmp.contains("rdf:Description"))
        assertTrue(result.unresolved.isEmpty())
    }
}
