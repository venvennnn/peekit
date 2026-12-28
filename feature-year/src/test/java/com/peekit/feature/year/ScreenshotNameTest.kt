package com.peekit.feature.year

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotNameTest {
    @Test
    fun findsScreenshotsByNameOrFolder() {
        assertTrue(YearGallery.isScreenshot("Screenshot_20261203-101500.png", "Pictures/"))
        assertTrue(YearGallery.isScreenshot("Screen Shot 2026.png", "Pictures/"))
        assertTrue(YearGallery.isScreenshot("IMG_1.png", "Pictures/Screenshots/"))
        assertFalse(YearGallery.isScreenshot("IMG_20261203.jpg", "DCIM/Camera/"))
    }
}
