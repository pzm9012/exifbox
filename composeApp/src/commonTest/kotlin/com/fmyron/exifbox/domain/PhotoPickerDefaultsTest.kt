package com.fmyron.exifbox.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoPickerDefaultsTest {

    @Test
    fun storedSystemWinsEvenWhenSystemPickerUnsupported() {
        assertEquals(
            PhotoPickerMode.SYSTEM,
            PhotoPickerDefaults.decode(stored = "system", systemPickerSupported = false),
        )
    }

    @Test
    fun storedApplicationWinsOnNewSystem() {
        assertEquals(
            PhotoPickerMode.APPLICATION,
            PhotoPickerDefaults.decode(stored = "app", systemPickerSupported = true),
        )
    }

    @Test
    fun defaultsToSystemWhenSupported() {
        assertEquals(
            PhotoPickerMode.SYSTEM,
            PhotoPickerDefaults.decode(stored = null, systemPickerSupported = true),
        )
    }

    @Test
    fun defaultsToApplicationWhenSystemPickerUnsupported() {
        assertEquals(
            PhotoPickerMode.APPLICATION,
            PhotoPickerDefaults.decode(stored = "", systemPickerSupported = false),
        )
    }

    @Test
    fun storedDocumentsWins() {
        assertEquals(
            PhotoPickerMode.DOCUMENTS,
            PhotoPickerDefaults.decode(stored = "documents", systemPickerSupported = true),
        )
    }

    @Test
    fun encodeMatchesStoredKeys() {
        assertEquals("system", PhotoPickerDefaults.encode(PhotoPickerMode.SYSTEM))
        assertEquals("documents", PhotoPickerDefaults.encode(PhotoPickerMode.DOCUMENTS))
        assertEquals("app", PhotoPickerDefaults.encode(PhotoPickerMode.APPLICATION))
    }
}
