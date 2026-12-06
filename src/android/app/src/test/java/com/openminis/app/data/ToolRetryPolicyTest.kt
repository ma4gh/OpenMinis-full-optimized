package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ToolRetryPolicy 的 JVM 单元测试。纯逻辑，无 Android 框架。
 */
class ToolRetryPolicyTest {

    @Test
    fun `400 retries once with fixed args`() {
        val d = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.BAD_REQUEST_400, attemptIndex = 0, turnRetriesUsed = 0)
        assertEquals(ToolRetryPolicy.Action.RETRY_WITH_FIXED_ARGS, d.action)
    }

    @Test
    fun `400 second failure does not retry`() {
        val d = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.BAD_REQUEST_400, attemptIndex = 1, turnRetriesUsed = 1)
        assertEquals(ToolRetryPolicy.Action.DO_NOT_RETRY, d.action)
    }

    @Test
    fun `timeout retries after trim, but not after trim already happened`() {
        val first = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.TIMEOUT_OR_OVERFLOW, attemptIndex = 0, turnRetriesUsed = 0, trimmedAlready = false)
        assertEquals(ToolRetryPolicy.Action.RETRY_AFTER_TRIM, first.action)
        val second = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.TIMEOUT_OR_OVERFLOW, attemptIndex = 0, turnRetriesUsed = 1, trimmedAlready = true)
        assertEquals(ToolRetryPolicy.Action.SKIP_AND_TELL_MODEL, second.action)
    }

    @Test
    fun `404 never retries`() {
        val d = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.NOT_FOUND_404, attemptIndex = 0, turnRetriesUsed = 0)
        assertEquals(ToolRetryPolicy.Action.SKIP_AND_TELL_MODEL, d.action)
    }

    @Test
    fun `turn budget of 3 blocks further retries`() {
        val d = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.SERVER_5XX, attemptIndex = 0, turnRetriesUsed = 3)
        assertEquals(ToolRetryPolicy.Action.DO_NOT_RETRY, d.action)
    }

    @Test
    fun `429 backs off 2s and retries once`() {
        val d = ToolRetryPolicy.decide(ToolRetryPolicy.ToolErrorKind.RATE_LIMIT_429, attemptIndex = 0, turnRetriesUsed = 0)
        assertEquals(ToolRetryPolicy.Action.RETRY_WITH_BACKOFF, d.action)
        assertEquals(2_000L, d.delayMs)
    }

    @Test
    fun `classify prefers timeout text over status`() {
        assertEquals(
            ToolErrorKind.TIMEOUT_OR_OVERFLOW,
            ToolRetryPolicy.classify(httpStatus = 200, message = "No response from the server for 120 seconds", isTimeout = false),
        )
        assertEquals(
            ToolErrorKind.BAD_REQUEST_400,
            ToolRetryPolicy.classify(httpStatus = 400, message = "bad args", isTimeout = false),
        )
    }
}
