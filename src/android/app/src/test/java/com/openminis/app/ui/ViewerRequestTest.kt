package com.openminis.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [batch2-viewer-decode] Guards the pure zoom decision behind
 * [rememberViewerRequest]: at rest (and exactly at the threshold) the
 * viewer decodes screen-sized; past it, full resolution.
 *
 * The Coil request itself is only observable through a real decode, so the
 * end-to-end proof is manual (open a 4000px photo, pinch past 2x, detail
 * sharpens instead of upscaling a blurry bitmap). What this pins is the
 * boundary: a threshold drift would either waste full-res decodes on
 * every pinch or never sharpen at all.
 */
class ViewerRequestTest {

    @Test
    fun `at rest and exactly at the threshold the screen-sized request is used`() {
        assertFalse(viewerNeedsFullRes(1f))
        assertFalse(viewerNeedsFullRes(VIEWER_FULL_RES_SCALE_THRESHOLD))
    }

    @Test
    fun `past the threshold full resolution is requested`() {
        assertTrue(viewerNeedsFullRes(2.01f))
        assertTrue(viewerNeedsFullRes(8f))
    }

    @Test
    fun `threshold is a 2x pinch`() {
        assertEquals(2f, VIEWER_FULL_RES_SCALE_THRESHOLD)
    }
}
