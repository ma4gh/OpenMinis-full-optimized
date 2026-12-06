package com.openminis.app.ui.sandbox

import com.openminis.app.ProductionSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [OPT-007-pdf-window] Guards the windowed PDF preview in FilePreviewScreen:
 * only the visible pages (+ overscan) stay decoded; scrolled-away pages are
 * recycled. The memory proof is manual (open a 50-page PDF, scroll, watch
 * peak heap drop from ~165 MB eager to ~17 MB steady state); what this pins
 * is the window arithmetic + the structural facts (per-page render, cache
 * eviction, no eager decode-all accumulator), so a later edit can't silently
 * restore the eager path.
 */
class PdfWindowedTest {

    @Test
    fun `window covers visible range plus overscan on each side`() {
        val w = pdfWindowRange(firstVisible = 10, lastVisible = 12, pageCount = 50)
        assertEquals(8, w.first)
        assertEquals(14, w.last)
    }

    @Test
    fun `window clamps at the start of the document`() {
        val w = pdfWindowRange(firstVisible = 0, lastVisible = 1, pageCount = 50)
        assertEquals(0, w.first)
        assertEquals(3, w.last)
    }

    @Test
    fun `window clamps at the end of the document`() {
        val w = pdfWindowRange(firstVisible = 48, lastVisible = 49, pageCount = 50)
        assertEquals(46, w.first)
        assertEquals(49, w.last)
    }

    @Test
    fun `eviction keep is wider than the prefetch overscan`() {
        // Eviction must keep MORE than LazyColumn composes beyond the visible
        // range, or it recycles a bitmap that is still on screen.
        assertTrue(PDF_EVICT_KEEP > PDF_WINDOW_OVERSCAN)
        val w = pdfWindowRange(firstVisible = 10, lastVisible = 12, pageCount = 50, overscan = PDF_EVICT_KEEP)
        assertEquals(5, w.first)
        assertEquals(17, w.last)
    }

    @Test
    fun `empty document yields an empty window`() {
        assertTrue(pdfWindowRange(0, 0, 0).isEmpty())
        assertTrue(pdfWindowRange(0, 0, -3).isEmpty())
    }

    @Test
    fun `single page document keeps just that page`() {
        val w = pdfWindowRange(0, 0, 1)
        assertEquals(0, w.first)
        assertEquals(0, w.last)
    }

    @Test
    fun `preview decodes per page with eviction, never all pages up front`() {
        val src = ProductionSources.read("ui/sandbox/FilePreviewScreen.kt")
        assertTrue(src.contains("PdfWindowedPages"))
        assertTrue(src.contains("private fun renderPdfPage"))
        assertTrue(src.contains("evictOutside"))
        assertTrue(src.contains("recycleAll()"))
        assertTrue(src.contains(".recycle()"))
        // The eager path: one LaunchedEffect decoding every page into a
        // List<Bitmap> before the list could show anything.
        assertFalse(
            "eager decode-all accumulator must not come back",
            src.contains("val out = ArrayList<Bitmap>(renderer.pageCount)"),
        )
        assertFalse(src.contains("pages = out"))
        // One render opens its own renderer per page (no held-open renderer
        // lifecycle to race with composition/disposal).
        assertTrue(src.contains("private fun loadPdfInfo"))
    }
}
