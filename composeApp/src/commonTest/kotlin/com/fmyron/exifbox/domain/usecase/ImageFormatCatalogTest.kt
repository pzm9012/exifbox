package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 格式红线的唯一事实源（铁律 3）此前只有 Android 端 parity test 间接覆盖，
 * 这里锁死 RAW / HEIC / 可原地写 / 扩展名映射四类行为。
 */
class ImageFormatCatalogTest {

    @Test
    fun rawFormatsDetectedByExtensionAndMime() {
        listOf("a.dng", "b.ARW", "c.cr2", "d.CR3", "e.nef", "f.raf", "g.orf", "h.rw2", "i.raw").forEach { name ->
            assertTrue(ImageFormatCatalog.isRawFormat("image/jpeg", name), "$name 应按扩展名识别为 RAW")
        }
        listOf("image/x-adobe-dng", "image/x-sony-arw", "IMAGE/X-CANON-CR2", "image/raw").forEach { mime ->
            assertTrue(ImageFormatCatalog.isRawFormat(mime, "IMG_0001.jpg"), "$mime 应按 MIME 识别为 RAW")
        }
        assertFalse(ImageFormatCatalog.isRawFormat("image/jpeg", "IMG_0001.jpg"))
        assertFalse(ImageFormatCatalog.isRawFormat("image/jpeg", "no-ext"))
    }

    @Test
    fun heicFormatsDetectedByExtensionAndMime() {
        listOf("a.heic", "b.HEIF").forEach { name ->
            assertTrue(ImageFormatCatalog.isHeicFormat("image/jpeg", name), "$name 应按扩展名识别为 HEIC")
        }
        listOf("image/heic", "image/heif", "IMAGE/HEIC-SEQUENCE", "image/heif-sequence").forEach { mime ->
            assertTrue(ImageFormatCatalog.isHeicFormat(mime, "IMG_0001.jpg"), "$mime 应按 MIME 识别为 HEIC")
        }
        assertFalse(ImageFormatCatalog.isHeicFormat("image/jpeg", "IMG_0001.jpg"))
    }

    @Test
    fun inPlaceWritableOnlyAcceptsDocumentedMimes() {
        listOf("image/jpeg", "image/jpg", "image/png", "image/webp").forEach { mime ->
            assertTrue(ImageFormatCatalog.isInPlaceWritableFormat(mime, "cover.jpg"), "$mime 应可原地写")
        }
        listOf(
            "image/heic" to "a.heic",
            "image/x-adobe-dng" to "a.dng",
            "image/gif" to "a.gif",
            "image/tiff" to "a.tif",
        ).forEach { (mime, name) ->
            assertFalse(ImageFormatCatalog.isInPlaceWritableFormat(mime, name), "$mime/$name 不应可原地写")
        }
    }

    @Test
    fun rawAndHeicNeverWritable() {
        // 回归保护：新增格式映射时不能顺手把 RAW / HEIC 变成可写
        ImageFormatCatalog.RAW_EXTENSIONS.forEach { ext ->
            assertFalse(
                ImageFormatCatalog.isInPlaceWritableFormat("image/jpeg", "photo.$ext"),
                "RAW .$ext 不应可原地写",
            )
        }
        ImageFormatCatalog.HEIC_EXTENSIONS.forEach { ext ->
            assertFalse(
                ImageFormatCatalog.isInPlaceWritableFormat("image/heic", "photo.$ext"),
                "HEIC .$ext 不应可原地写",
            )
        }
    }

    @Test
    fun mimeFromExtensionCoversCatalogAndUnknownReturnsNull() {
        assertEquals("image/jpeg", ImageFormatCatalog.mimeFromExtension("IMG_0001.JPG"))
        assertEquals("image/jpeg", ImageFormatCatalog.mimeFromExtension("IMG_0001.jpeg"))
        assertEquals("image/heic", ImageFormatCatalog.mimeFromExtension("IMG_0001.HEIC"))
        assertEquals("image/x-adobe-dng", ImageFormatCatalog.mimeFromExtension("IMG_0001.dng"))
        assertEquals("image/x-panasonic-rw2", ImageFormatCatalog.mimeFromExtension("IMG_0001.rw2"))
        assertNull(ImageFormatCatalog.mimeFromExtension("IMG_0001.gif"))
        assertNull(ImageFormatCatalog.mimeFromExtension("no-ext"))
    }
}
