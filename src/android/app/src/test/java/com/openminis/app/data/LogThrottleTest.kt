package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [LogThrottle] 的纯逻辑测试。
 * 只测节流、采样和计数，不调 android.util.Log。
 */
class LogThrottleTest {

    @Test
    fun `ERROR is never throttled`() {
        val throttle = LogThrottle()
        assertTrue(throttle.shouldEmit("net", LogThrottle.Level.ERROR, 1000L))
        assertTrue(throttle.shouldEmit("net", LogThrottle.Level.ERROR, 1000L))
        assertTrue(throttle.shouldEmit("net", LogThrottle.Level.ERROR, 1001L))
        assertEquals(3L, throttle.stats().emitted)
        assertEquals(0L, throttle.stats().throttled)
    }

    @Test
    fun `same tag INFO within one second is throttled to one`() {
        val throttle = LogThrottle()
        assertTrue(throttle.shouldEmit("ui", LogThrottle.Level.INFO, 1000L))
        assertFalse(throttle.shouldEmit("ui", LogThrottle.Level.INFO, 1500L))
        assertFalse(throttle.shouldEmit("ui", LogThrottle.Level.INFO, 1999L))
        assertTrue(throttle.shouldEmit("ui", LogThrottle.Level.INFO, 2000L))
        assertEquals(2L, throttle.stats().emitted)
        assertEquals(2L, throttle.stats().throttled)
    }

    @Test
    fun `different tags are throttled independently`() {
        val throttle = LogThrottle()
        assertTrue(throttle.shouldEmit("a", LogThrottle.Level.DEBUG, 1000L))
        assertTrue(throttle.shouldEmit("b", LogThrottle.Level.DEBUG, 1000L))
        assertFalse(throttle.shouldEmit("a", LogThrottle.Level.DEBUG, 1100L))
        assertFalse(throttle.shouldEmit("b", LogThrottle.Level.DEBUG, 1100L))
    }

    @Test
    fun `WARN skips time throttling but still samples`() {
        val throttle = LogThrottle(sampleRate = 0.5)
        assertTrue(throttle.shouldEmit("w", LogThrottle.Level.WARN, 1000L, sampleRoll = 0.1))
        assertTrue(throttle.shouldEmit("w", LogThrottle.Level.WARN, 1001L, sampleRoll = 0.1))
        assertFalse(throttle.shouldEmit("w", LogThrottle.Level.WARN, 1002L, sampleRoll = 0.9))
        assertEquals(1L, throttle.stats().sampledOut)
    }

    @Test
    fun `sample rate drops INFO above the roll threshold`() {
        val throttle = LogThrottle(sampleRate = 0.5)
        assertTrue(throttle.shouldEmit("s", LogThrottle.Level.INFO, 1000L, sampleRoll = 0.49))
        assertFalse(throttle.shouldEmit("s", LogThrottle.Level.INFO, 2000L, sampleRoll = 0.5))
        assertEquals(1L, throttle.stats().sampledOut)
    }

    @Test
    fun `stats count seen emitted throttled and sampledOut`() {
        val throttle = LogThrottle()
        throttle.shouldEmit("t", LogThrottle.Level.INFO, 1000L)
        throttle.shouldEmit("t", LogThrottle.Level.INFO, 1100L)
        throttle.shouldEmit("t", LogThrottle.Level.ERROR, 1100L)
        val stats = throttle.stats()
        assertEquals(3L, stats.seen)
        assertEquals(2L, stats.emitted)
        assertEquals(1L, stats.throttled)
        assertEquals(0L, stats.sampledOut)
    }

    @Test
    fun `reset clears state and counters`() {
        val throttle = LogThrottle()
        throttle.shouldEmit("t", LogThrottle.Level.INFO, 1000L)
        throttle.shouldEmit("t", LogThrottle.Level.INFO, 1100L)
        throttle.reset()
        assertEquals(0L, throttle.stats().seen)
        assertTrue(throttle.shouldEmit("t", LogThrottle.Level.INFO, 1100L))
    }
}
