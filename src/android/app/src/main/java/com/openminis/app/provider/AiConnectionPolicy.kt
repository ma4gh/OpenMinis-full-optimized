package com.openminis.app.provider

import com.openminis.app.data.ContextSizeMeter
import com.openminis.app.data.ModelRouter
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMError
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.data.model.ThinkingLevel

/**
 * AI 连接稳定性策略（2026-12-06 用户要求：把和 AI 连接的
 * 路线升级得更稳定）。纯逻辑，不碰网络、不碰密钥、不碰
 * Android 框架；调用方是 ChatViewModel 的流循环与三家
 * 客户端的超时常量。
 *
 * 链路现状（追踪 2026-12-06，改之前）：
 * ```
 * ChatViewModel.sendMessage
 *   → ProviderFactory.create(instance, apiKey, model, …)
 *   → currentProvider.streamMessage(...)（流循环，每轮重建请求）
 *   → provider.streamMessageClamped → rawStreamMessage（OkHttp SSE）
 *   → 失败：同模型重试 ladder → 组内 fallback（buildFallbackProviders）
 * ```
 * 已经有的（不要重复造）：同模型重试 [1,2,4]s ×3（仅
 * NetworkError/TransientError）、组内 fallback、400 溢出自愈
 * （offload 最大块）、首包看门狗（ResponseIdleTimeoutSetting，
 * 默认 120s）、NetworkMonitor 断网时清连接池（防 stale h2）。
 *
 * 本文件补的缺口：
 * 1. 分层超时：连接 / 首包 / 写 / 套接字读分开设，不再一个
 *    120s/600s 死等。数值见 [TimeoutLayers]；三家客户端的
 *    connectTimeout 已按此改成 15s，readTimeout 保持 600s
 *    （传输上限，由首包看门狗先行判断死活）。
 * 2. 重试分类 + 退避抖动：429/5xx/网络抖动才重试，最多 3 次，
 *    指数 [1,2,4]s + ±25% 抖动；400 参数错、401 鉴权错不做
 *    同模型重试（401 可切另一家实例，见 [RetryDecision]）。
 * 3. 超时降级：第二次重试起，超时类错误降 thinking 到 OFF，
 *    并用 [StreamResume] 从已收文本续接，不原样重发同一份
 *    大请求；ladder 耗尽走组内 fallback（小模型/另一家）。
 * 4. 切换通知：fallback 切提供商/模型时，日志行与用户可见
 *    提示由这里统一格式（ChatViewModel 原来各写一份）。
 * 5. 重试裁剪（[RetryTrim]）：同模型重试不再原样重发大请求。按重试
 *    次数升级预算（70% → 50% → 35%）与保留轮数（4 → 3 → 2 轮），
 *    整条删最旧的非关键消息；滚动摘要、最近 N 轮与最新一条消息钉住
 *    不删。只裁本次请求的临时副本（RequestContextBuilder 的 trim 钩子
 *    作用在 compacted() 返回的新列表上），不改 agentHistory 与持久
 *    历史；400 溢出自愈（offload 最大块）另有专属路径，这里不拆任何
 *    一条消息的内容，只整条删旧消息。
 *
 * 禁区：本文件不读、不写、不记任何密钥与鉴权头；错误分类
 * 只看 LLMError 的类型与 httpStatus，绝不把请求体、响应体
 * 或 header 写进日志（见 PluginSafety.DENIED_PROVIDER_SURFACES）。
 */
object AiConnectionPolicy {

    /** 分层超时（秒）。 */
    object TimeoutLayers {
        /** 建连：15s。建连都建不上，重试也没用，早点失败早点切。 */
        const val CONNECT_SEC = 15
        /** 写请求体：30s（与三家客户端原有 writeTimeout 一致）。 */
        const val WRITE_SEC = 30
        /** 首包：120s，与 ResponseIdleTimeoutSetting.DEFAULT_SECONDS 一致（用户可调）。 */
        const val FIRST_BYTE_SEC = 120
        /** 套接字读：600s，传输上限，永不先放弃；死活由首包/空闲看门狗判断。 */
        const val SOCKET_READ_SEC = 600
        /** 流中间静默：60s 无数据即判为断线，走续接，不等 600s 读超时。 */
        const val IDLE_CHUNK_SEC = 60
    }

    /** 同模型重试上限次数（与 ChatViewModel 原有 ladder 一致）。 */
    const val MAX_RETRY_ATTEMPTS = 3

    /** 退避 ladder（秒）：指数 1/2/4，见 [retryDelaySec] 的抖动。 */
    val RETRY_DELAYS_SEC = intArrayOf(1, 2, 4)

    /** 一次失败后的处置。 */
    enum class RetryDecision {
        /** 同一家重试（退避 + 抖动）。 */
        RETRY_SAME,
        /** 不在同家重试，切另一家实例/模型（组内 fallback）。 */
        FALLBACK_ONLY,
        /** 不重试不切，直接报给用户。 */
        TERMINAL,
    }

    /**
     * 错误分类（只看类型与 httpStatus）——2026-12-06 任务 4 与
     * ChatViewModel 循环内联分类逐项对齐后的版本（对照表见
     * AiConnectionPolicyContrastTest；分歧 D1/D4/D7/D13/D15）：
     * - NetworkError、TransientError（无状态码的断线/TTFB/空流、
     *   或 5xx）→ 同家重试；
     * - RateLimited（429）、TransientError 429、ProviderError 5xx
     *   （含 httpStatus 为空但 detail 行首带 `[503]` 的）、
     *   InvalidApiKey、CertificateError → 不在同家重试，切另一家实例/模型；
     * - ProviderError 其他状态（含 400/404 参数错）→ 也切另一家：
     *   原来这里判 TERMINAL，但循环内联的 isFallbackable 早就有意把
     *   所有 ProviderError 都判可 fallback（400 可能是模型专属的参数
     *   拒绝，另一家可能接得住；链耗尽后仍原样报给用户）。上下文溢出
     *   的 400 不走这里——调用方在 decide 之前先跑溢出自愈；
     * - TransientError 其他 4xx → 不重试（带 4xx 状态的 Transient
     *   不是 transient，内联原来误重试，已对齐到这里）；
     * - DecodingError / Unknown（无 partial 流时）、Cancelled → 不重试。
     *   有 partial 流的 Decoding/Unknown 由 [decide] 另行处理
     *   （续接重试，耗尽后 fallback），不在本函数里。
     */
    fun classify(error: LLMError): RetryDecision = when (error) {
        is LLMError.NetworkError -> RetryDecision.RETRY_SAME
        is LLMError.TransientError -> when (error.httpStatus) {
            null -> RetryDecision.RETRY_SAME
            429 -> RetryDecision.FALLBACK_ONLY
            in 500..599 -> RetryDecision.RETRY_SAME
            else -> RetryDecision.TERMINAL
        }
        is LLMError.RateLimited -> RetryDecision.FALLBACK_ONLY
        // 401：另一家实例的密钥可能正常，切过去是合理的；
        // 但绝不在同家重试（同一把钥匙不会突然变对）。
        // 5xx：模型本身挂了，同家重试没用（ladder 耗尽后 decide
        // 也会走到 fallback；这里直接 FALLBACK_ONLY，不占 ladder）。
        // 其他 4xx：见上面 KDoc 的 D7——跟内联 isFallbackable 对齐。
        // 注意 httpStatus 为空但 detail 行首是 `[503]` 的也算 5xx
        // （LLMError.isHttpServerError 认这个前缀，D15），同属本支。
        is LLMError.ProviderError -> RetryDecision.FALLBACK_ONLY
        is LLMError.InvalidApiKey -> RetryDecision.FALLBACK_ONLY
        is LLMError.CertificateError -> RetryDecision.FALLBACK_ONLY
        else -> RetryDecision.TERMINAL
    }

    /**
     * 唯一的重试决策入口（任务 4）：循环的 catch 块只调这个，不再
     * 自己算 isRateLimit / is5xx / isTransient / isFallbackable /
     * shouldFallback。classify() 是“第一次该做什么”，本函数再叠加
     * ladder 状态与 partial 流：
     * - classify 说 RETRY_SAME 且 ladder 还有次数 → RETRY_SAME；
     * - classify 说 RETRY_SAME 但 ladder 已耗尽 → TransientError 5xx
     *   走 FALLBACK_ONLY（内联 is5xx 的原意），其余（断线/空流）
     *   走 TERMINAL（换模型也救不了死网）；
     * - classify 说 FALLBACK_ONLY / TERMINAL → 原样返回（与 ladder 无关）；
     * - DecodingError / Unknown 且本轮已出过内容（partial 流断流）→
     *   视为 transient：ladder 内 RETRY_SAME（续接），耗尽后
     *   FALLBACK_ONLY；无 partial 时仍是 TERMINAL；
     * - 非 LLMError → TERMINAL。
     *
     * @param retryAttempt 已重试次数（ChatViewModel 的 retryAttempt，
     * 递增之后的值）；[maxRetries] 是 ladder 长度（AUTO_RETRY_DELAYS_SEC.size）。
     */
    fun decide(
        error: Throwable,
        retryAttempt: Int,
        maxRetries: Int,
        isPartialStreamFailure: Boolean,
    ): RetryDecision {
        val llm = error as? LLMError ?: return RetryDecision.TERMINAL
        if (isPartialStreamFailure && (llm is LLMError.DecodingError || llm is LLMError.Unknown)) {
            return if (retryAttempt < maxRetries) RetryDecision.RETRY_SAME else RetryDecision.FALLBACK_ONLY
        }
        return when (val first = classify(llm)) {
            RetryDecision.RETRY_SAME -> if (retryAttempt < maxRetries) {
                RetryDecision.RETRY_SAME
            } else if (llm is LLMError.TransientError && llm.isHttpServerError) {
                RetryDecision.FALLBACK_ONLY
            } else {
                RetryDecision.TERMINAL
            }
            else -> first
        }
    }

    /**
     * 是否“模型本身的问题”（任务 5，ModelRouter.recordFailure 的记账
     * 条件，与 ModelRouter 的文档一致：超时 / 5xx / 配额才记）。
     * 鉴权错（InvalidApiKey/401）、证书错、参数错（400）不记——
     * 记了会把“钥匙错了”误判成“模型挂了”而错误降级。
     */
    fun isModelItselfFailure(error: LLMError): Boolean = when (error) {
        is LLMError.NetworkError -> true
        is LLMError.TransientError -> true
        is LLMError.RateLimited -> true
        is LLMError.ProviderError -> error.isHttpServerError
        else -> false
    }

    /**
     * 退避延迟（秒）：ladder [1,2,4] + 每档 ±25% 抖动，避免
     * 多端同时重试打爆同一家。attempt 从 0 数；超限取最后一档。
     */
    fun retryDelaySec(attempt: Int, random: java.util.Random = java.util.Random()): Int {
        val base = RETRY_DELAYS_SEC.getOrElse(attempt) { RETRY_DELAYS_SEC.last() }
        val jitter = 1.0 + (random.nextDouble() * 0.5 - 0.25)
        return maxOf(1, (base * jitter).toInt())
    }

    /**
     * 超时后是否降级：第二次重试起（attempt >= 2，即已经重试过
     * 一次还失败），且错误是超时类（断线、TTFB 超时、空流——
     * 都没有 HTTP 状态码）。attempt 是“已重试次数”（ChatViewModel
     * 的 retryAttempt 在递增之后的值）。
     * 降级动作（调用方做）：thinking → OFF（[degradedThinkingLevel]），
     * 并用 [StreamResume] 从已收文本续接；ladder 耗尽后走
     * 组内 fallback（另一家/小模型）。
     */
    fun shouldDegrade(attempt: Int, error: LLMError): Boolean {
        if (attempt < 2) return false
        return when (error) {
            is LLMError.NetworkError -> true
            is LLMError.TransientError -> error.httpStatus == null
            else -> false
        }
    }

    /** 降级后的 thinking：直接关掉推理，少等首包、少烧算力。 */
    fun degradedThinkingLevel(@Suppress("UNUSED_PARAMETER") current: ThinkingLevel): ThinkingLevel =
        ThinkingLevel.OFF

    /**
     * 重试时上下文裁剪（2026-12-06 收尾第 5 项）。
     *
     * 问题：重试 ladder 只换了退避时间与 thinking，请求本身原样重发——
     * 一份刚超时/断线的大请求，重发大概率再超时/再断线，还多烧一次
     * token。裁剪与 thinking 降级配合：thinking 关掉少等首包，裁剪让
     * 请求本身变小。
     *
     * 规则（纯函数，只返回新列表，不改入参与任何持久状态）：
     * - 只在重试时裁（attempt <= 0 原样返回），且只裁大请求：估算
     *   <= [MIN_TRIM_THRESHOLD_TOKENS] 的小请求不值得动；
     * - 按重试次数升级：预算为本次请求估算的 70% → 50% → 35%，保留
     *   最近用户轮数 4 → 3 → 2 轮；越往后越激进；
     * - 钉住不删：最新一条消息、滚动摘要（`<context-summary>` 所在
     *   消息）、最近 N 轮真实用户消息；
     * - 只在真实用户消息边界切：切口前的整轮（user/assistant/tool
     *   结果）一起丢，tool_use 与 tool_result 不拆散；切口实在落不
     *   到用户边界时才退到最早钉住消息之前，拆散的 pair 由下游
     *   dropOrphanedToolParts 修掉；
     * - 只整条删消息，不改任何一条消息的内容：单条消息过大是 400
     *   溢出自愈（offload 最大块）的事，不在这里重复做；单条消息
     *   本身就超预算时也只做到“钉住集合为止”，不删钉住内容。
     *
     * 估算默认走 [ContextSizeMeter]（与 ContextUsage 计量同一把尺）；
     * 测试可注入固定估算。调用方在 RequestContextBuilder.Input.trim
     * 里接（先 frozen trim 再 retry trim），trim 作用在 compacted()
     * 返回的新列表上，agentHistory 全程不动。
     */
    object RetryTrim {
        /** 低于此估算的请求不裁：小请求裁了省不下什么，反丢连贯性。 */
        const val MIN_TRIM_THRESHOLD_TOKENS = 8_000

        /** 滚动摘要的标记：携带它的消息钉住不删。 */
        const val SUMMARY_MARKER = "<context-summary>"

        /** 第 attempt 次重试的预算 = 本次请求估算 × 该比例。attempt 从 1 数。 */
        fun budgetFraction(attempt: Int): Double = when {
            attempt <= 1 -> 0.70
            attempt == 2 -> 0.50
            else -> 0.35
        }

        /** 第 attempt 次重试保留的最近真实用户轮数。attempt 从 1 数。 */
        fun keepRecentUserTurns(attempt: Int): Int = when {
            attempt <= 1 -> 4
            attempt == 2 -> 3
            else -> 2
        }

        data class TrimResult(
            /** 裁剪后的请求消息（新列表，与入参脱钩）。 */
            val messages: List<LLMMessage>,
            val droppedMessages: Int,
            val droppedTokens: Int,
            /** 保留下来的真实用户轮数。 */
            val keptUserTurns: Int,
            val budgetTokens: Int,
            val estimatedTokensBefore: Int,
            val estimatedTokensAfter: Int,
        ) {
            val trimmed: Boolean get() = droppedMessages > 0
        }

        /**
         * 按 [attempt] 裁剪本次重试的请求。attempt <= 0、空列表或小请求
         * 时原样返回（内容相同的新列表）。
         */
        fun trimForRetry(
            messages: List<LLMMessage>,
            attempt: Int,
            estimateTokens: (LLMMessage) -> Int = { message -> ContextSizeMeter.estimateTokens(message) },
        ): TrimResult {
            val perMsg = messages.map { estimateTokens(it) }
            val total = perMsg.sum()
            val keepTurns = keepRecentUserTurns(attempt)
            val unchanged = TrimResult(
                messages = messages.toList(),
                droppedMessages = 0,
                droppedTokens = 0,
                keptUserTurns = messages.count { isRealUserText(it) },
                budgetTokens = total,
                estimatedTokensBefore = total,
                estimatedTokensAfter = total,
            )
            if (attempt <= 0 || messages.isEmpty() || total <= MIN_TRIM_THRESHOLD_TOKENS) return unchanged
            val budget = (total * budgetFraction(attempt)).toInt()
            val pinned = pinnedIndices(messages, keepTurns)
            val minPinned = pinned.minOrNull() ?: 0
            // prefix[i] = messages[0..<i] 的估算 token。
            val prefix = IntArray(messages.size + 1)
            for (i in messages.indices) prefix[i + 1] = prefix[i] + perMsg[i]
            // 切口候选：最早钉住消息之前（含）的真实用户消息边界，按从旧
            // 到新排列；minPinned 本身是最后的兜底（钉住消息之前已无用户
            // 边界时用，宁可切在轮中间也不删钉住内容）。
            val candidates = (messages.indices.filter { it <= minPinned && isRealUserText(messages[it]) } + minPinned)
                .distinct().sorted()
            // 取“删得最少且进预算”的切口；没有一个切口能进预算时取最大
            // 允许切口（删到只剩钉住集合为止的尽力而为）。
            var bestCut = 0
            for (cut in candidates) {
                val kept = total - prefix[cut]
                if (kept <= budget) {
                    bestCut = cut
                    break
                }
                bestCut = cut
            }
            if (bestCut == 0) return unchanged
            val kept = messages.subList(bestCut, messages.size).toList()
            return TrimResult(
                messages = kept,
                droppedMessages = bestCut,
                droppedTokens = prefix[bestCut],
                keptUserTurns = kept.count { isRealUserText(it) },
                budgetTokens = budget,
                estimatedTokensBefore = total,
                estimatedTokensAfter = total - prefix[bestCut],
            )
        }

        /** 钉住的消息下标：最新一条 + 摘要消息 + 最近 N 轮真实用户消息。 */
        private fun pinnedIndices(messages: List<LLMMessage>, keepUserTurns: Int): Set<Int> {
            val pinned = mutableSetOf<Int>()
            if (messages.isNotEmpty()) pinned.add(messages.lastIndex)
            messages.forEachIndexed { idx, msg -> if (carriesSummary(msg)) pinned.add(idx) }
            var turnsLeft = keepUserTurns
            for (idx in messages.indices.reversed()) {
                if (turnsLeft <= 0) break
                if (isRealUserText(messages[idx])) {
                    pinned.add(idx)
                    turnsLeft--
                }
            }
            return pinned
        }

        /** 携带滚动摘要的消息（content 或 Text part 含标记）。 */
        fun carriesSummary(msg: LLMMessage): Boolean {
            if (msg.content.contains(SUMMARY_MARKER)) return true
            return msg.contentParts.any { it is AgentContentPart.Text && it.text.contains(SUMMARY_MARKER) }
        }

        /**
         * 真实用户消息：USER 角色、有文字、不带 tool_result、不是
         * app 插入的运行时提醒或子代理回调。复刻
         * RequestContextBuilder.isRealUserText 的判定（provider 层不
         * 依赖 ui.chat 的内部实现，故此处保留一份小的镜像判定）。
         */
        fun isRealUserText(msg: LLMMessage): Boolean {
            if (msg.role != LLMMessage.Role.USER) return false
            if (msg.contentParts.any { it is AgentContentPart.ToolResult }) return false
            val text = msg.content.ifBlank {
                msg.contentParts.filterIsInstance<AgentContentPart.Text>().joinToString("\n") { it.text }
            }.trim()
            if (text.isEmpty()) return false
            return !text.startsWith("[escaped: system-reminder>") && !text.startsWith("<agent_callback")
        }
    }

    /** 降级顺序（ModelRouter 的权威顺序）：先 STRONG，不行再 FAST。 */
    fun fallbackTiers(): List<ModelRouter.ModelTier> = ModelRouter.fallbackOrder()

    /** 按任务路由（ModelRouter 的直接委托，供压缩/标题等轻任务选小模型）。 */
    fun routeForTask(task: ModelRouter.TaskKind, strongAvailable: Boolean): ModelRouter.Route =
        ModelRouter.route(task, strongAvailable)

    /** 切换提供商/模型时的日志行（与 ChatViewModel 原有格式一致）。 */
    fun switchLogLine(fromModel: String, toModel: String, reason: String): String =
        "🔀 $reason on $fromModel, switching to $toModel"

    /** 切换提供商/模型时给用户看的提示（与原有 fallback info 块格式一致）。 */
    fun switchNoticeText(fromModel: String, toModel: String, reason: String): String =
        "⚠️ $fromModel: $reason\n🔄 Switched to $toModel"
}
