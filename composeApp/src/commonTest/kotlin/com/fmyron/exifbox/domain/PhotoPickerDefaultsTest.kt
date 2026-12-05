package com.fmyron.exifbox.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoPickerDefaultsTest {

    @Test
    fun storedValuesRoundTripAccurately() {
        assertEquals(PhotoPickerMode.SYSTEM, PhotoPickerDefaults.decode("system"))
        assertEquals(PhotoPickerMode.DOCUMENTS, PhotoPickerDefaults.decode("documents"))
        assertEquals(PhotoPickerMode.APPLICATION, PhotoPickerDefaults.decode("app"))
        assertEquals("system", PhotoPickerDefaults.encode(PhotoPickerMode.SYSTEM))
        assertEquals("documents", PhotoPickerDefaults.encode(PhotoPickerMode.DOCUMENTS))
        assertEquals("app", PhotoPickerDefaults.encode(PhotoPickerMode.APPLICATION))
    }

    @Test
    fun defaultsToApplicationWhenUnset() {
        assertEquals(PhotoPickerMode.APPLICATION, PhotoPickerDefaults.decode(null))
        assertEquals(PhotoPickerMode.APPLICATION, PhotoPickerDefaults.decode(""))
        assertEquals(PhotoPickerMode.APPLICATION, PhotoPickerDefaults.decode("unknown"))
    }

    @Test
    fun saveModePreferenceCodecWorks() {
        assertEquals(SaveModePreference.ASK_EVERY_TIME, SaveModePreferenceDefaults.decode(null))
        assertEquals(SaveModePreference.ASK_EVERY_TIME, SaveModePreferenceDefaults.decode("UNKNOWN"))
        assertEquals(SaveModePreference.MODIFY_ORIGINAL, SaveModePreferenceDefaults.decode("MODIFY_ORIGINAL"))
        assertEquals(SaveModePreference.SAVE_AS_NEW, SaveModePreferenceDefaults.decode("SAVE_AS_NEW"))
        assertEquals("ASK_EVERY_TIME", SaveModePreferenceDefaults.encode(SaveModePreference.ASK_EVERY_TIME))
        assertEquals("MODIFY_ORIGINAL", SaveModePreferenceDefaults.encode(SaveModePreference.MODIFY_ORIGINAL))
        assertEquals("SAVE_AS_NEW", SaveModePreferenceDefaults.encode(SaveModePreference.SAVE_AS_NEW))
    }
}
