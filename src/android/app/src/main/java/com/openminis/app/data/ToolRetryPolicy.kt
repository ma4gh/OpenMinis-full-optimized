package com.openminis.app.data

/**
 * 工具失败分级重试（003，智能度第 3 项）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 provider / ViewModel，
 * 可在 JVM 单元测试里直接跑。
 *
 * 背景（已核实，Issue #181）：
 * 现在的 `RequestBudget` 只限每轮工具调用次数（默认 10），
 * 不分错误类型。400 / 超时后整轮卡住或重复同样调用，
 * Retry 又重发同一份大请求——死亡螺旋。
 *
 * 规则（每条都写死了上限，不要在调用方再加重试）：
 * - 400（参数错）：只修参重试 1 次。调用方重试前必须先把
 *   超大参数走 `ContextOffload` 落盘 / 用
 *   `ContextOffload.isOffloadPlaceholder` 拦截占位符回写，
 *   否则重试的还是同一份错参数。
 * - 超时 / 上下文溢出：先裁剪（`FastCompaction.trimOnly`）
 *   再重试 1 次；裁剪后仍超就不再重试，直接告诉模型。
 * - 404（东西不存在）：不重试，直接跳过并告诉模型。
 * - 429 / 5xx：退避重试 1 次（2 秒），再失败就不重试。
 * - 每 tool 调用最多 1 次重试，每轮总重试最多 3 次。
 *   超了就 `DO_NOT_RETRY`，模型必须换方法，而不是再试一次。
 */
object ToolRetryPolicy {

    /** 每个工具调用最多重试几次。1 次，写死。 */
    const val MAX_RETRIES_PER_TOOL_CALL = 1

    /** 每轮总重试最多几次。3 次，写死。 */
    const val MAX_RETRIES_PER_TURN = 3

    enum class ToolErrorKind {
        BAD_REQUEST_400,
        TIMEOUT_OR_OVERFLOW,
        NOT_FOUND_404,
        RATE_LIMIT_429,
        SERVER_5XX,
        UNKNOWN,
    }

    enum class Action {
        /** 修好参数再试一次（只适用于 400）。 */
        RETRY_WITH_FIXED_ARGS,
        /** 先裁剪再试一次（只适用于超时 / 溢出）。 */
        RETRY_AFTER_TRIM,
        /** 退避后试一次（只适用于 429 / 5xx）。 */
        RETRY_WITH_BACKOFF,
        /** 不重试，跳过这个工具，把原因告诉模型。 */
        SKIP_AND_TELL_MODEL,
        /** 不重试，也不必告诉模型（已到上限时用）。 */
        DO_NOT_RETRY,
    }

    data class RetryDecision(
        val action: Action,
        /** 本次决策允许的延迟毫秒数（退避用，0 表示立即）。 */
        val delayMs: Long = 0L,
        /** 给日志 / 模型看的一行原因。 */
        val reason: String,
    )

    /**
     * 按状态码 + 错误文本分类。文本匹配是启发式的（provider 的
     * 措辞不统一），状态码优先；都没有就按 UNKNOWN 处理，
     * 不要猜成可重试。
     */
    fun classify(httpStatus: Int?, message: String?, isTimeout: Boolean = false): ToolErrorKind {
        if (isTimeout) return ToolErrorKind.TIMEOUT_OR_OVERFLOW
        val msg = message.orEmpty().lowercase()
        if (msg.contains("context_length_exceeded") || msg.contains("context length") ||
            msg.contains("no response from the server for") || msg.contains("120 seconds")
        ) return ToolErrorKind.TIMEOUT_OR_OVERFLOW
        return when (httpStatus) {
            400 -> ToolErrorKind.BAD_REQUEST_400
            404 -> ToolErrorKind.NOT_FOUND_404
            429 -> ToolErrorKind.RATE_LIMIT_429
            in 500..599 -> ToolErrorKind.SERVER_5XX
            else -> ToolErrorKind.UNKNOWN
        }
    }

    /**
     * @param attemptIndex 这是第几次失败（0 = 第一次失败）。
     * @param turnRetriesUsed 本轮已经重试过几次。
     * @param trimmedAlready 超时 / 溢出时是否已经裁剪过一次。
     */
    fun decide(
        kind: ToolErrorKind,
        attemptIndex: Int,
        turnRetriesUsed: Int,
        trimmedAlready: Boolean = false,
    ): RetryDecision {
        if (turnRetriesUsed >= MAX_RETRIES_PER_TURN) {
            return RetryDecision(Action.DO_NOT_RETRY, reason = "turn retry budget exhausted ($turnRetriesUsed/$MAX_RETRIES_PER_TURN)")
        }
        if (attemptIndex >= MAX_RETRIES_PER_TOOL_CALL) {
            return RetryDecision(Action.DO_NOT_RETRY, reason = "per-tool retry budget exhausted")
        }
        return when (kind) {
            ToolErrorKind.BAD_REQUEST_400 -> RetryDecision(
                Action.RETRY_WITH_FIXED_ARGS,
                reason = "bad request: fix arguments (strip oversized args / offload first) and retry once",
            )
            ToolErrorKind.TIMEOUT_OR_OVERFLOW -> if (trimmedAlready) {
                RetryDecision(
                    Action.SKIP_AND_TELL_MODEL,
                    reason = "timeout/overflow after trim: do not resend the same large request",
                )
            } else {
                RetryDecision(
                    Action.RETRY_AFTER_TRIM,
                    reason = "timeout/overflow: trim context first, then retry once",
                )
            }
            ToolErrorKind.NOT_FOUND_404 -> RetryDecision(
                Action.SKIP_AND_TELL_MODEL,
                reason = "not found: retrying the same call cannot succeed",
            )
            ToolErrorKind.RATE_LIMIT_429 -> RetryDecision(
                Action.RETRY_WITH_BACKOFF, delayMs = 2_000L,
                reason = "rate limited: back off 2s and retry once",
            )
            ToolErrorKind.SERVER_5XX -> RetryDecision(
                Action.RETRY_WITH_BACKOFF, delayMs = 2_000L,
                reason = "server error: back off 2s and retry once",
            )
            ToolErrorKind.UNKNOWN -> RetryDecision(
                Action.SKIP_AND_TELL_MODEL,
                reason = "unknown error: do not guess a retry",
            )
        }
    }
}
