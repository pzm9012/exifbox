package com.fmyron.exifbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedImportPathGuardTest {

    @Test
    fun rejectsTraversalPathSeparatorsAndSpecialSegments() {
        assertFalse(SharedImportPathGuard.isSafeFileName(""))
        assertFalse(SharedImportPathGuard.isSafeFileName("   "))
        assertFalse(SharedImportPathGuard.isSafeFileName("."))
        assertFalse(SharedImportPathGuard.isSafeFileName(".."))
        assertFalse(SharedImportPathGuard.isSafeFileName("../secret.jpg"))
        assertFalse(SharedImportPathGuard.isSafeFileName("sub/photo.jpg"))
        assertFalse(SharedImportPathGuard.isSafeFileName("sub\\photo.jpg"))
        assertFalse(SharedImportPathGuard.isSafeFileName("bad\u0000.jpg"))
    }

    @Test
    fun acceptsNormalBasenamesAndVerifiesContainment() {
        assertTrue(SharedImportPathGuard.isSafeFileName("1234-ABCD_IMG_0001.HEIC"))
        assertTrue(SharedImportPathGuard.isSafeFileName("photo..v2.jpg"))

        val base = "/private/var/mobile/Containers/Shared/AppGroup/123/SharedImports"
        assertTrue(
            SharedImportPathGuard.isPathInsideDirectory(
                baseDirPath = base,
                candidatePath = "$base/1234-ABCD_IMG_0001.HEIC",
            ),
        )
        assertFalse(
            SharedImportPathGuard.isPathInsideDirectory(
                baseDirPath = base,
                candidatePath = base,
            ),
        )
        assertFalse(
            SharedImportPathGuard.isPathInsideDirectory(
                baseDirPath = base,
                candidatePath = "$base/../Library/Preferences/com.fmyron.exifbox.plist",
            ),
        )
        assertFalse(
            SharedImportPathGuard.isPathInsideDirectory(
                baseDirPath = base,
                candidatePath = "${base}Other/1234.jpg",
            ),
        )
    }
}
