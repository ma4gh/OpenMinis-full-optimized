package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ModelListRefresh] 的纯逻辑测试。
 * 只测刷新间隔和进行中去重，不调网络。
 */
class ModelListRefreshTest {

    @Test
    fun `never refreshed means refresh now`() {
        assertTrue(ModelListRefresh.shouldRefresh(0L, 1_000L, isForeground = true))
        assertTrue(ModelListRefresh.shouldRefresh(0L, 1_000L, isForeground = false))
    }

    @Test
    fun `in-flight refresh is deduplicated`() {
        assertFalse(
            ModelListRefresh.shouldRefresh(
                lastRefreshMs = 0L,
                nowMs = 1_000L,
                isForeground = true,
                inFlight = true,
            ),
        )
        assertFalse(
            ModelListRefresh.shouldRefresh(
                lastRefreshMs = 1_000L,
                nowMs = 1_000L + ModelListRefresh.FOREGROUND_INTERVAL_MS,
                isForeground = true,
                inFlight = true,
            ),
        )
    }

    @Test
    fun `foreground refreshes at most every 30 minutes`() {
        val last = 10_000L
        assertFalse(ModelListRefresh.shouldRefresh(last, last + 29 * 60 * 1000L, isForeground = true))
        assertTrue(ModelListRefresh.shouldRefresh(last, last + 30 * 60 * 1000L, isForeground = true))
        assertTrue(ModelListRefresh.shouldRefresh(last, last + 60 * 60 * 1000L, isForeground = true))
    }

    @Test
    fun `background refreshes at most every 6 hours`() {
        val last = 10_000L
        assertFalse(ModelListRefresh.shouldRefresh(last, last + 5 * 60 * 60 * 1000L, isForeground = false))
        assertTrue(ModelListRefresh.shouldRefresh(last, last + 6 * 60 * 60 * 1000L, isForeground = false))
    }

    @Test
    fun `clock going backwards does not trigger a refresh`() {
        assertFalse(ModelListRefresh.shouldRefresh(10_000L, 9_000L, isForeground = true))
    }

    @Test
    fun `state transitions update last refresh only on success`() {
        val started = ModelListRefresh.RefreshState(lastRefreshMs = 1_000L).markStarted()
        assertTrue(started.inFlight)
        assertFalse(ModelListRefresh.shouldRefresh(started, nowMs = 100_000L, isForeground = true))

        val succeeded = started.markSucceeded(nowMs = 100_000L)
        assertEquals(100_000L, succeeded.lastRefreshMs)
        assertFalse(succeeded.inFlight)

        val failed = ModelListRefresh.RefreshState(lastRefreshMs = 1_000L)
            .markStarted()
            .markFailed()
        assertEquals(1_000L, failed.lastRefreshMs)
        assertFalse(failed.inFlight)
    }

    @Test
    fun `next refresh due is last refresh plus the interval`() {
        val last = 10_000L
        assertEquals(
            last + ModelListRefresh.FOREGROUND_INTERVAL_MS,
            ModelListRefresh.nextRefreshDueMs(last, last, isForeground = true),
        )
        assertEquals(
            last + ModelListRefresh.BACKGROUND_INTERVAL_MS,
            ModelListRefresh.nextRefreshDueMs(last, last, isForeground = false),
        )
    }
}
