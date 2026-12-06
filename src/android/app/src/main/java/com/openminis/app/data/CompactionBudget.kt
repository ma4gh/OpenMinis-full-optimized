package com.openminis.app.data

import kotlinx.coroutines.withTimeoutOrNull

/**
 * 压缩的总时间预算（001 P0-3）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架，
 * 可在 JVM 单元测试里直接跑。
 *
 * 背景（已核实，见 CORRECTIONS.md）：
 * 1.14 的“压缩有时间上限”只管单次调用，不管“重试 + fallback
 * 串行”的总时间——用户仍会遇到 10+ 分钟的转圈。本文件补的是
 * **总预算**：从触发压缩那一刻起计时，最坏 60 秒内必须有可用
 * 结果（裁剪版也算），超时 / 失败 / 取消都走裁剪版继续。
 *
 * 约定：
 * - 单次 LLM 摘要调用超时 25 秒（默认），超时即放弃这次调用，
 *   不再串行试下一个模型。
 * - 整个压缩过程最多 1 次 LLM 调用（[DEFAULT_MAX_LLM_ATTEMPTS]）。
 *   不要在这里加“失败换个模型再试一次”——那正是 10 分钟的来源。
 * - 预算只管时间，不管 token 数。token 门控在
 *   [ContextPolicy] / [com.openminis.app.ui.chat.ContextTrimPlanner]
 *   那边，已经有了。
 */
object CompactionBudget {

    /** 单次 LLM 摘要调用的硬超时。默认 25 秒（任务要求 20–30 秒）。 */
    const val DEFAULT_SINGLE_CALL_TIMEOUT_MS = 25_000L

    /** 从触发压缩到必须有可用结果的总预算。默认 60 秒。 */
    const val DEFAULT_TOTAL_BUDGET_MS = 60_000L

    /** 整个压缩过程最多几次 LLM 调用。1 次，写死，不可配大。 */
    const val DEFAULT_MAX_LLM_ATTEMPTS = 1

    data class Budget(
        val startedAtMs: Long,
        val singleCallTimeoutMs: Long = DEFAULT_SINGLE_CALL_TIMEOUT_MS,
        val totalBudgetMs: Long = DEFAULT_TOTAL_BUDGET_MS,
        val maxAttempts: Int = DEFAULT_MAX_LLM_ATTEMPTS,
        val attemptsUsed: Int = 0,
    ) {
        /** 本次压缩还剩多少毫秒（≤ 0 表示已耗尽）。 */
        fun remainingMs(nowMs: Long): Long =
            totalBudgetMs - (nowMs - startedAtMs)

        fun isExpired(nowMs: Long): Boolean = remainingMs(nowMs) <= 0

        /** 还能不能再调一次 LLM：没过期，且次数没用完。 */
        fun canAttemptLlm(nowMs: Long): Boolean =
            !isExpired(nowMs) && attemptsUsed < maxAttempts
    }

    fun start(
        nowMs: Long = System.currentTimeMillis(),
        singleCallTimeoutMs: Long = DEFAULT_SINGLE_CALL_TIMEOUT_MS,
        totalBudgetMs: Long = DEFAULT_TOTAL_BUDGET_MS,
    ): Budget = Budget(
        startedAtMs = nowMs,
        singleCallTimeoutMs = singleCallTimeoutMs,
        totalBudgetMs = totalBudgetMs,
    )

    fun markAttempt(budget: Budget): Budget =
        budget.copy(attemptsUsed = budget.attemptsUsed + 1)

    /**
     * 跑一次 LLM 摘要调用，带单次超时。超时返回 null，不抛异常，
     * 调用方据此降级到裁剪版。
     *
     * 注意：这里只管“这次调用别等太久”，总预算由调用方在每次
     * 步骤前用 [Budget.canAttemptLlm] / [Budget.isExpired] 再查一次。
     */
    suspend fun <T> withSingleCallTimeout(
        budget: Budget,
        block: suspend () -> T,
    ): T? = withTimeoutOrNull(budget.singleCallTimeoutMs) { block() }
}
