package com.fmyron.exifbox.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PhotoAssetRefTest {

    private fun asset(uri: String = "content://old/1") = PhotoAssetRef(
        id = "1",
        uriOrPath = uri,
        fileName = "IMG_1.jpg",
        mimeType = "image/jpeg",
        canModifyOriginal = true,
    )

    @Test
    fun withRenamedUriFollowsNewAddress() {
        val renamed = asset().withRenamedUri("content://new/1")
        // SAF renameDocument 后 id 与 uriOrPath 必须一起换，撤销/重读才不会打到失效地址
        assertEquals("content://new/1", renamed.uriOrPath)
        assertEquals("content://new/1", renamed.id)
        assertEquals("IMG_1.jpg", renamed.fileName)
    }

    @Test
    fun withRenamedUriIsNoOpForBlankUnchangedOrMissing() {
        val original = asset()
        assertSame(original, original.withRenamedUri(null))
        assertSame(original, original.withRenamedUri("  "))
        assertSame(original, original.withRenamedUri("content://old/1"))
    }
}
