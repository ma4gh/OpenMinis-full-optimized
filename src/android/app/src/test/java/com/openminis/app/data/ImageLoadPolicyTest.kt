package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ImageLoadPolicy] 的纯逻辑测试。
 * 只测分档、滚动暂停判断和单图内存上限，不调 Coil。
 */
class ImageLoadPolicyTest {

    @Test
    fun `small display width takes SMALL thumbnail`() {
        assertEquals(ImageLoadPolicy.ThumbnailSize.SMALL, ImageLoadPolicy.decideThumbnailSize(100))
        assertEquals(ImageLoadPolicy.ThumbnailSize.SMALL, ImageLoadPolicy.decideThumbnailSize(256))
        assertEquals(ImageLoadPolicy.ThumbnailSize.SMALL, ImageLoadPolicy.decideThumbnailSize(0))
    }

    @Test
    fun `medium display width takes MEDIUM thumbnail`() {
        assertEquals(ImageLoadPolicy.ThumbnailSize.MEDIUM, ImageLoadPolicy.decideThumbnailSize(257))
        assertEquals(ImageLoadPolicy.ThumbnailSize.MEDIUM, ImageLoadPolicy.decideThumbnailSize(720))
    }

    @Test
    fun `large display width takes FULL image`() {
        assertEquals(ImageLoadPolicy.ThumbnailSize.FULL, ImageLoadPolicy.decideThumbnailSize(721))
        assertEquals(ImageLoadPolicy.ThumbnailSize.FULL, ImageLoadPolicy.decideThumbnailSize(1920))
    }

    @Test
    fun `targetPx matches each size`() {
        assertEquals(256, ImageLoadPolicy.targetPx(ImageLoadPolicy.ThumbnailSize.SMALL))
        assertEquals(512, ImageLoadPolicy.targetPx(ImageLoadPolicy.ThumbnailSize.MEDIUM))
        assertNull(ImageLoadPolicy.targetPx(ImageLoadPolicy.ThumbnailSize.FULL))
    }

    @Test
    fun `fast scrolling pauses decoding, slow scrolling does not`() {
        assertTrue(ImageLoadPolicy.shouldPauseDecoding(true, 3_000f))
        assertFalse(ImageLoadPolicy.shouldPauseDecoding(true, 100f))
        assertFalse(ImageLoadPolicy.shouldPauseDecoding(false, 3_000f))
        assertFalse(ImageLoadPolicy.shouldPauseDecoding(false, 0f))
    }

    @Test
    fun `applyScrollState drives the injected controller`() {
        val calls = mutableListOf<String>()
        val controller = object : ImageLoadPolicy.ImageLoadController {
            override fun pauseDecoding() {
                calls.add("pause")
            }

            override fun resumeDecoding() {
                calls.add("resume")
            }
        }
        ImageLoadPolicy.applyScrollState(controller, true, 3_000f)
        ImageLoadPolicy.applyScrollState(controller, false, 0f)
        assertEquals(listOf("pause", "resume"), calls)
    }

    @Test
    fun `memoryBytes and cap check`() {
        // 100x100 ARGB_8888 = 40_000 bytes, well under the 16 MiB cap.
        assertEquals(40_000L, ImageLoadPolicy.memoryBytes(100, 100))
        assertFalse(ImageLoadPolicy.exceedsCap(100, 100))
        // 4000x4000 ARGB_8888 = 64 MiB, over the cap.
        assertTrue(ImageLoadPolicy.exceedsCap(4000, 4000))
    }

    @Test
    fun `downsample factor fits the image into the cap`() {
        assertEquals(1, ImageLoadPolicy.downsampleFactorToFit(100, 100))
        val factor = ImageLoadPolicy.downsampleFactorToFit(4000, 4000)
        assertTrue(factor >= 2)
        val downsampledBytes = ImageLoadPolicy.memoryBytes(4000 / factor, 4000 / factor)
        assertTrue(downsampledBytes <= ImageLoadPolicy.DEFAULT_MAX_IMAGE_BYTES)
    }
}
