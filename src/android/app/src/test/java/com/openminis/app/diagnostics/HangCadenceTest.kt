package com.openminis.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [batch2-battery] Guard for the HangDetector cadence change (1 s → 3 s
 * heartbeat, 3 s → 9 s threshold).
 *
 * The threshold is defined as 3 missed heartbeats, not as an absolute
 * duration: the heartbeat is posted with postDelayed on the main looper,
 * so one interval of scheduling jitter must never trip a hang. If either
 * constant changes, change both together and update the MinisApp comment
 * that states the cadence in words.
 */
class HangCadenceTest {

    @Test
    fun `threshold is three missed heartbeats`() {
        assertEquals(
            3 * HangDetector.HEARTBEAT_INTERVAL_MS,
            HangDetector.HANG_THRESHOLD_MS,
        )
    }

    @Test
    fun `interval is 3s and threshold is 9s`() {
        assertEquals(3_000L, HangDetector.HEARTBEAT_INTERVAL_MS)
        assertEquals(9_000L, HangDetector.HANG_THRESHOLD_MS)
    }
}
