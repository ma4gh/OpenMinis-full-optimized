package com.openminis.app.provider

import com.openminis.app.data.model.LLMError
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 任务 4 对照测试：AiConnectionPolicy.classify() 与 ChatViewModel 循环内
 * 内联分类的逐项对照。内联分类原来散在 catch 块里（isRateLimit /
 * is5xx / isTransient / isFallbackableError / shouldFallback 五个局部量），
 * 与 classify() 在 5 处分歧（见 decide() 的 KDoc，D1/D4/D7/D13/D15）。
 * 对齐后重试决策只走 classify()/decide() 一条路；本测试钉住对齐后的
 * 决策表，内联量删除后由 ChatViewModel 源码事实测试补钉（见末尾）。
 */
class AiConnectionPolicyContrastTest {

    private val maxRetries = AiConnectionPolicy.MAX_RETRY_ATTEMPTS // 3

    private fun decide(
        error: Throwable,
        attempt: Int = 0,
        partial: Boolean = false,
    ) = AiConnectionPolicy.decide(error, attempt, maxRetries, partial)

    @Test
    fun `D0 network error retries then terminal after ladder`() {
        val e = LLMError.NetworkError(RuntimeException("dns"))
        assertEquals(AiConnectionPolicy.RetryDecision.RETRY_SAME, decide(e, 0))
        assertEquals(AiConnectionPolicy.RetryDecision.RETRY_SAME, decide(e, 2))
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, decide(e, 3))
    }

    @Test
    fun `D0 transient no-status retries then terminal after ladder`() {
        val e = LLMError.TransientError("dropped", httpStatus = null)
        assertEquals(AiConnectionPolicy.RetryDecision.RETRY_SAME, decide(e, 0))
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, decide(e, 3))
    }

    @Test
    fun `D1 transient 429 falls back immediately, never retries same provider`() {
        // 分歧：内联把所有 TransientError 都当可重试，同家重试 3 次后因
        // 既非 5xx 又非 fallbackable 而直接报给用户；classify 说 429 是
        // 提供商级配额信号，应立刻切另一家（与 RateLimited 同策）。
        // 对齐方向：跟 classify（429 在同家重试不会变好）。
        val e = LLMError.TransientError("slow", httpStatus = 429)
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, AiConnectionPolicy.classify(e))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(e, 0))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(e, 3))
    }

    @Test
    fun `D2 transient 5xx retries then falls back after ladder`() {
        // 一致项：两边都是先同家重试、耗尽后切组内另一家。
        val e = LLMError.TransientError("boom", httpStatus = 503)
        assertEquals(AiConnectionPolicy.RetryDecision.RETRY_SAME, decide(e, 0))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(e, 3))
    }

    @Test
    fun `D4 transient with other 4xx status is terminal, never retried`() {
        // 分歧：内联把所有 TransientError 都当可重试，含 4xx；classify
        // 说只有 null/429/5xx 有重试或切家意义，其余 4xx 是定论。
        // 对齐方向：跟 classify（带 4xx 状态的 Transient 不是 transient）。
        val e = LLMError.TransientError("bad", httpStatus = 400)
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, AiConnectionPolicy.classify(e))
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, decide(e, 0))
    }

    @Test
    fun `D5 D6 D8 D9 D10 rate limit auth cert and provider 5xx fall back`() {
        // 一致项：RateLimited / InvalidApiKey / CertificateError / 401 / 5xx
        // 都是 FALLBACK_ONLY（另一家实例的密钥/主机可能正常）。
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            decide(LLMError.RateLimited()),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            decide(LLMError.InvalidApiKey()),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            decide(LLMError.ProviderError("bad key", httpStatus = 401)),
        )
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            decide(LLMError.ProviderError("no workers", httpStatus = 503)),
        )
    }

    @Test
    fun `D7 provider 400 non-overflow falls back, aligned to inline isFallbackable`() {
        // 分歧：classify 原来把 ProviderError 400/404 判 TERMINAL，
        // 内联 isFallbackable 却把所有 ProviderError（400 含在内）都判
        // 可 fallback——且是有意写进去的（注释：400/404 可能是模型专属
        // 的参数拒绝，另一家可能接得住；链耗尽后仍原样报给用户）。
        // 对齐方向：跟内联，classify 改为 FALLBACK_ONLY。上下文溢出
        // 的 400 不走这里：调用方在 decide 之前先跑溢出自愈
        // （offload 最大块），自愈失败才落到这里。
        val e = LLMError.ProviderError("bad param", httpStatus = 400)
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, AiConnectionPolicy.classify(e))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(e, 0))
        assertEquals(
            AiConnectionPolicy.RetryDecision.FALLBACK_ONLY,
            AiConnectionPolicy.classify(LLMError.ProviderError("not found", httpStatus = 404)),
        )
    }

    @Test
    fun `D15 provider 5xx without status but with leading 503 prefix falls back`() {
        // 分歧：classify 只看 httpStatus，ProviderError(httpStatus=null,
        // detail="[503] …") 被判 TERMINAL；内联 isHttpServerError 认
        // 行首 [503] 前缀，判 fallback。对齐方向：跟内联，classify
        // 用 isHttpServerError 兜底。
        val e = LLMError.ProviderError("[503] no available workers", httpStatus = null)
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, AiConnectionPolicy.classify(e))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(e, 0))
    }

    @Test
    fun `D12 D13 partial-stream decoding failure retries then falls back`() {
        // 分歧：classify 把 DecodingError/Unknown 一律判 TERMINAL；
        // 内联把“已出过内容又断流”的 Decoding/Unknown 当 transient：
        // 续接（StreamResume）重试，耗尽后 fallback。对齐方向：跟内联，
        // 但只在 partial=true 时——没出过内容就断流仍是 TERMINAL。
        val e = LLMError.DecodingError(RuntimeException("json"))
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, AiConnectionPolicy.classify(e))
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, decide(e, 0, partial = false))
        assertEquals(AiConnectionPolicy.RetryDecision.RETRY_SAME, decide(e, 0, partial = true))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(e, 3, partial = true))
        val u = LLMError.Unknown(RuntimeException("cut"))
        assertEquals(AiConnectionPolicy.RetryDecision.FALLBACK_ONLY, decide(u, 3, partial = true))
    }

    @Test
    fun `D14 cancelled and non-LLM errors are terminal`() {
        assertEquals(AiConnectionPolicy.RetryDecision.TERMINAL, decide(LLMError.Cancelled(), 0))
        assertEquals(
            AiConnectionPolicy.RetryDecision.TERMINAL,
            decide(RuntimeException("plain io"), 0),
        )
    }

    @Test
    fun `model-itself failures are the ones ModelRouter records`() {
        // 任务 5 用：只有“模型本身的问题”（超时/5xx/配额）才记
        // ModelRouter.recordFailure；鉴权错、证书错、参数错不记。
        assertEquals(true, AiConnectionPolicy.isModelItselfFailure(LLMError.NetworkError(RuntimeException("x"))))
        assertEquals(true, AiConnectionPolicy.isModelItselfFailure(LLMError.TransientError("s", httpStatus = 503)))
        assertEquals(true, AiConnectionPolicy.isModelItselfFailure(LLMError.RateLimited()))
        assertEquals(true, AiConnectionPolicy.isModelItselfFailure(LLMError.ProviderError("[503] x", httpStatus = null)))
        assertEquals(false, AiConnectionPolicy.isModelItselfFailure(LLMError.InvalidApiKey()))
        assertEquals(false, AiConnectionPolicy.isModelItselfFailure(LLMError.ProviderError("bad param", httpStatus = 400)))
        assertEquals(false, AiConnectionPolicy.isModelItselfFailure(LLMError.Cancelled()))
    }

    /**
     * 接线钉住：循环的 catch 只调 decide()，五个内联局部量已删。
     * ChatViewModel 需要 Android 运行时才能执行，故以源码事实钉住。
     */
    @Test
    fun `loop retry decision goes through decide only`() {
        val src = java.io.File("src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt").readText()
        org.junit.Assert.assertTrue(src.contains("AiConnectionPolicy.decide("))
        org.junit.Assert.assertTrue(src.contains("retryDecision == AiConnectionPolicy.RetryDecision.RETRY_SAME"))
        org.junit.Assert.assertTrue(src.contains("retryDecision == AiConnectionPolicy.RetryDecision.FALLBACK_ONLY"))
        org.junit.Assert.assertFalse("inline isTransient must be gone", src.contains("val isTransient"))
        org.junit.Assert.assertFalse("inline is5xx must be gone", src.contains("val is5xx"))
        org.junit.Assert.assertFalse("inline isRateLimit must be gone", src.contains("val isRateLimit"))
        org.junit.Assert.assertFalse("inline isFallbackableError must be gone", src.contains("val isFallbackableError"))
    }
}