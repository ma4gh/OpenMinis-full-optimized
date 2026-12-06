package com.openminis.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import com.openminis.app.data.ImageLoadPolicy

/**
 * [audit-ux] Coil-side wiring for [ImageLoadPolicy] (007, P1-1).
 *
 * The policy itself is pure logic (no Coil dependency, JVM-testable) and
 * until now had zero callers: the only decode ceiling in production was
 * [DisplayBitmapLimits.limitDisplaySize], applied at the markdown image
 * site, and bare `AsyncImage(model = uri)` everywhere else. Coil sizes a
 * bare request from the layout, so a 64 dp thumbnail tile was still
 * decoding the full-resolution bitmap first.
 *
 * This helper builds the request the policy describes: a fixed-size
 * thumbnail tile takes the SMALL tier (target edge 256 px, which covers a
 * 64 dp tile up to xxxhdpi). `remember(data)` makes the request stable
 * across recompositions so Coil does not restart the load; [ImageRequest]
 * implements value equality, so a rebuilt-but-equal request is a no-op.
 *
 * Deliberately NOT wired here:
 * - Scroll pause/resume ([ImageLoadPolicy.ImageLoadController]): Coil 2
 *   has no global pause-decode API, so a literal wiring would be wrong.
 *   The decode ceiling + this size cap are the parts that map onto Coil.
 * - Full-screen viewers: see [rememberViewerRequest] — screen-sized by
 *   default, full resolution only while pinched past the zoom threshold.
 *   Only fixed-size thumbnail tiles use the helper above.
 */
@Composable
fun rememberThumbnailRequest(data: Any?): ImageRequest {
    val context = LocalContext.current
    return remember(context, data) {
        val targetPx = ImageLoadPolicy.targetPx(ImageLoadPolicy.ThumbnailSize.SMALL)
        ImageRequest.Builder(context)
            .data(data)
            // Two-arg form: the size(width, height) overload is the one
            // used in-project (DisplayBitmapLimits.limitDisplaySize).
            .apply { if (targetPx != null) size(targetPx, targetPx) }
            .build()
    }
}

/**
 * [batch2-viewer-decode] Full-screen viewer decode: screen-sized by default,
 * original resolution only while pinched past the zoom threshold.
 *
 * Why an explicit size at all: a bare `AsyncImage(model)` lets Coil size
 * from the layout constraints, which for a fillMaxSize viewer IS the screen
 * — but only while the image is unzoomed. Once the user pinches to 8x, the
 * screen-sized bitmap is just upscaled and blurry; and on any layout path
 * where a dimension is unbounded (scrollable ancestors) Coil falls back to
 * the intrinsic size and decodes the full-resolution bitmap — the exact
 * failure [DisplayBitmapLimits] documents for markdown images. An explicit
 * screen box + [Precision.INEXACT] makes the default decode bounded on
 * every path, and crossing [VIEWER_FULL_RES_SCALE_THRESHOLD] swaps in a
 * [Size.ORIGINAL] request so zoomed detail is real pixels, not upscale.
 * Both requests are memory-cached under their own keys, so zooming back
 * out reloads the screen-sized bitmap from cache instead of re-decoding.
 *
 * Note the KDoc above ("full-screen viewers need full resolution") is now
 * stale for the *default* view: they need full resolution only while
 * zoomed. The thumbnail helper is unchanged.
 */

/** Pinch scale past which the viewer re-requests the image at full resolution. */
const val VIEWER_FULL_RES_SCALE_THRESHOLD = 2f

/** Pure decision, unit-tested in ViewerRequestTest. */
fun viewerNeedsFullRes(scale: Float): Boolean = scale > VIEWER_FULL_RES_SCALE_THRESHOLD

@Composable
fun rememberViewerRequest(data: Any?, fullRes: Boolean): ImageRequest {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    return remember(context, data, fullRes, configuration) {
        val builder = ImageRequest.Builder(context).data(data)
        if (fullRes) {
            builder.size(Size.ORIGINAL)
        } else {
            val w = with(density) { configuration.screenWidthDp.dp.toPx().toInt() }
            val h = with(density) { configuration.screenHeightDp.dp.toPx().toInt() }
            builder.size(w, h).precision(Precision.INEXACT)
        }
        builder.build()
    }
}
