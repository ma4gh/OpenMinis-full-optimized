package com.openminis.app.ui.sandbox

import com.openminis.app.ProductionSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [batch2-pdf-mem] Guards the PDF decode sizing: width follows the screen
 * (capped at the old fixed 1600 px so large tablets don't regress), and the
 * bitmap config is RGB_565 (2 bytes/px, no alpha — PDF pages are opaque
 * white) instead of ARGB_8888.
 *
 * The memory proof is manual (open a 50-page PDF, watch peak heap); what
 * this pins is the arithmetic + the config, so a later edit can't silently
 * restore the fixed 1600 px width or the 4-byte config.
 */
class PdfPreviewSizingTest {

    @Test
    fun `target width follows the screen up to the 1600px cap`() {
        assertEquals(720, pdfPageTargetWidth(720))
        assertEquals(1080, pdfPageTargetWidth(1080))
        assertEquals(1600, pdfPageTargetWidth(2560))
        assertEquals(1600, pdfPageTargetWidth(1600))
    }

    @Test
    fun `degenerate screen widths clamp to 1px, never 0 or negative`() {
        assertEquals(1, pdfPageTargetWidth(0))
        assertEquals(1, pdfPageTargetWidth(-50))
    }

    @Test
    fun `pages decode as RGB_565, not ARGB_8888`() {
        val src = ProductionSources.read("ui/sandbox/FilePreviewScreen.kt")
        assertTrue(src.contains("Bitmap.Config.RGB_565"))
        assertTrue(
            "PdfPreview must not create ARGB_8888 bitmaps: ${src.indexOf("ARGB_8888")}",
            !src.contains("Bitmap.Config.ARGB_8888"),
        )
    }
}
