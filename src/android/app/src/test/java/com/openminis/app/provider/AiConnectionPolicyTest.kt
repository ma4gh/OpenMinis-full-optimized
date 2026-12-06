package com.openminis.app.provider

import com.openminis.app.data.ModelRouter
import com.openminis.app.data.model.LLMError
import com.openminis.app.data.model.ThinkingLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AiConnectionPolicy 的 JVM 单元测试。纯逻辑，无网络、无 Android 框架。
 */
class AiConnectionPolicyTest {

    @Test
    fun `network error retries same provider`() {
        assertEquals(
            AiConnectionPolicy.RetryDecision.RETRY_SAME,
            AiConnectionPolicy.classify(LLMError.NetworkError(RuntimeException("dns"))),
        )
    }

    @Test
    fun `transient 5xx retries same provider, 429 falls back`() {
        assertEquals(
            AiConnectionPolicy.RetryDecision.RETRY_SAME,
            AiConnectionPolicy.classify(LLMError.TransientError("boom", httpStatus = 503)),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.TransientError("slow", httpStatus = 429)),
        )
        // 无状态码的 TransientError（断线 / TTFB / 空流）：同家重试。
        assertEquals(
            AiConnectionPolicy.RetryDecision.RETRY_SAME,
            AiConnectionPolicy.classify(LLMError.TransientError("dropped", httpStatus = null)),
        )
    }

    @Test
    fun `rate limited falls back, never retries same provider`() {
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.RateLimited()),
        )
    }

    @Test
    fun `400 param error falls back, 401 falls back to another instance`() {
        // 2026-12-06 任务 4（D7）：原来这里断言 400 是 TERMINAL，但循环
        // 内联的 isFallbackable 早就有意把所有 ProviderError 都判可
        // fallback（400 可能是模型专属的参数拒绝，另一家可能接得住；
        // 链耗尽后仍原样报给用户）。对齐方向是跟内联，classify 改为
        // FALLBACK_ONLY；上下文溢出的 400 由调用方在 decide 之前自愈，
        // 不走这条路。见 AiConnectionPolicyContrastTest 的 D7 用例。
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.ProviderError("bad param", httpStatus = 400)),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.ProviderError("bad key", httpStatus = 401)),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.ProviderError("no workers", httpStatus = 503)),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.InvalidApiKey()),
        )
    }

    @Test
    fun `cancelled and decoding errors are terminal`() {
        assertEquals(
            AiConnectionPolicy.RetryDecision.TERMINAL,
            AiConnectionPolicy.classify(LLMError.Cancelled()),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.TERMINAL,
            AiConnectionPolicy.classify(LLMError.DecodingError(RuntimeException("json"))),
        )
    }

    @Test
    fun `retry delay is ladder with jitter, bounded`() {
        val random = java.util.Random(42)
        repeat(20) {
            val d0 = AiConnectionPolicy.retryDelaySec(0, random)
            assertTrue("attempt 0 delay=$d0", d0 in 1..1)
            val d1 = AiConnectionPolicy.retryDelaySec(1, random)
            assertTrue("attempt 1 delay=$d1", d1 in 1..2)
            val d2 = AiConnectionPolicy.retryDelaySec(2, random)
            assertTrue("attempt 2 delay=$d2", d2 in 3..5)
        }
        // 超限取最后一档。
        assertTrue(AiConnectionPolicy.retryDelaySec(99, java.util.Random(1)) in 3..5)
    }

    @Test
    fun `degrade only on second retry of timeout-like errors`() {
        val net = LLMError.NetworkError(RuntimeException("x"))
        assertFalse(AiConnectionPolicy.shouldDegrade(0, net))
        assertFalse(AiConnectionPolicy.shouldDegrade(1, net))
        assertTrue(AiConnectionPolicy.shouldDegrade(2, net))
        // 有状态码的 5xx 不是超时类：不降级（同家重试即可）。
        assertFalse(
            AiConnectionPolicy.shouldDegrade(2, LLMError.TransientError("s", httpStatus = 503)),
        )
        // 无状态码的 TransientError（断线/TTFB）：降级。
        assertTrue(
            AiConnectionPolicy.shouldDegrade(2, LLMError.TransientError("t", httpStatus = null)),
        )
        // 400 参数错：不降级（根本不重试）。
        assertFalse(
            AiConnectionPolicy.shouldDegrade(2, LLMError.ProviderError("p", httpStatus = 400)),
        )
        assertEquals(
            ThinkingLevel.OFF,
            AiConnectionPolicy.degradedThinkingLevel(ThinkingLevel.MEDIUM),
        )
    }

    @Test
    fun `fallback order comes from ModelRouter strong then fast`() {
        assertEquals(
            listOf(ModelRouter.ModelTier.STRONG, ModelRouter.ModelTier.FAST),
            AiConnectionPolicy.fallbackTiers(),
        )
        // 轻任务走 FAST（ModelRouter 的委托）。
        assertEquals(
            ModelRouter.ModelTier.FAST,
            AiConnectionPolicy.routeForTask(ModelRouter.TaskKind.TITLE, strongAvailable = true).tier,
        )
    }

    @Test
    fun `switch log and notice name both models`() {
        val log = AiConnectionPolicy.switchLogLine("A", "B", "Rate limited")
        assertTrue(log.contains("A") && log.contains("B") && log.contains("Rate limited"))
        val notice = AiConnectionPolicy.switchNoticeText("A", "B", "Rate limited")
        assertTrue(notice.contains("A") && notice.contains("B"))
    }
}
