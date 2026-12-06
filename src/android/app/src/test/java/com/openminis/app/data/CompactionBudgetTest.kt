package com.openminis.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CompactionBudget 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 VERIFICATION.md：
 * `./gradlew :app:testGithubDebugUnitTest --tests 'com.openminis.app.data.CompactionBudgetTest'`
 */
class CompactionBudgetTest {

    @Test
    fun `fresh budget can attempt once and has 60s total`() {
        val b = CompactionBudget.start(nowMs = 1_000L)
        assertTrue(b.canAttemptLlm(nowMs = 1_000L))
        assertEquals(60_000L, b.remainingMs(nowMs = 1_000L))
        assertFalse(b.isExpired(nowMs = 1_000L))
    }

    @Test
    fun `after one attempt no second llm call is allowed`() {
        val b = CompactionBudget.markAttempt(CompactionBudget.start(nowMs = 0L))
        assertFalse(b.canAttemptLlm(nowMs = 1_000L))
    }

    @Test
    fun `total budget expiry blocks llm even with attempts left`() {
        val b = CompactionBudget.start(nowMs = 0L)
        assertTrue(b.isExpired(nowMs = 60_001L))
        assertFalse(b.canAttemptLlm(nowMs = 60_001L))
    }

    @Test
    fun `single call timeout returns null instead of hanging`() = runBlocking {
        val b = CompactionBudget.start(nowMs = 0L, singleCallTimeoutMs = 50L)
        val out = CompactionBudget.withSingleCallTimeout(b) {
            kotlinx.coroutines.delay(5_000L)
            "never"
        }
        assertNull(out)
    }

    @Test
    fun `fast call returns its value`() = runBlocking {
        val b = CompactionBudget.start(nowMs = 0L)
        val out = CompactionBudget.withSingleCallTimeout(b) { "summary" }
        assertEquals("summary", out)
    }
}
