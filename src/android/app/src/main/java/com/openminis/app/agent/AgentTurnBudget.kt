package com.openminis.app.agent

import android.content.Context

/**
 * 整轮预算（任务 3，2026-12-06）。
 *
 * 背景：原来只有轮次一个上限，且是写死的 500（[AgentLoopLimits.MAX_AGENT_TURNS]，
 * 主对话与子代理共用）。500 轮意味着一次失控的工具循环可以在用户不知情的
 * 情况下跑几十分钟、烧几十万 token；轮次到了之前没有任何时间 / 花费维度的
 * 刹车。本文件把“一次用户发送能跑多远”收成三个维度的预算，任一到顶就停：
 * 轮次、墙钟时间、累计 token 花费。
 *
 * 默认值（可配置，不是写死）：
 * - 轮次 100：正常多步任务（查资料 → 写文件 → 验结果）用不完，失控循环
 *   会在 100 轮内被拦下；旧的 500 不再是任何一处的默认值。
 * - 时间 30 分钟：一次发送半小时没出最终答案，基本是卡住了，让用户决定
 *   是否继续，而不是在后台默默烧下去。
 * - token 200k：按“每轮输入+输出”的 API 上报花费累计（见
 *   ChatViewModel.runAgentLoopBody 的 spentTokens）。没有 usage 上报的
 *   提供商按本轮文本长度 /4 估算，会低估（不含重试 attempt 的花费），
 *   所以这只是兜底刹车，不是精确账单。
 *
 * 生效位置：ChatViewModel.runAgentLoopBody 每轮开始前检查时间 / token，
 * 轮次由 for 循环上界（min（子代理 cap，预算轮次））保证；到顶走与原来
 * 轮次上限同一条收尾（finalizeAtTurnLimit，中文提示 + 可 Resume），
 * 不抛错、不丢已产出的内容。
 *
 * 子代理（helper）：轮次取 min（helperConfig.maxTurns，预算轮次），时间 /
 * token 预算不对子代理单独算——子代理已有自己的分钟预算
 * （DelegateTaskArgs.minutes + wrap-up），再叠加父对话的 30 分钟 / 200k
 * 会把“父对话派了 3 个子代理各跑 10 分钟”这种正常扇出误判为超支。
 *
 * 配置：SharedPreferences `agent_loop_prefs`，minis-config 路径
 * `agentLoop.maxTurns` / `agentLoop.maxDurationMinutes` /
 * `agentLoop.maxTokens`（ConfigBuiltins.registerAgentLoop），与设置 UI
 * 读同一份值。读不到 / 越界时钳制到合法范围，不抛错。
 */
object AgentTurnBudget {

    /** SharedPreferences 文件名（与 ConfigBuiltins 共用）。 */
    const val PREFS_NAME = "agent_loop_prefs"

    const val KEY_MAX_TURNS = "agent_loop_max_turns"
    const val KEY_MAX_DURATION_MINUTES = "agent_loop_max_duration_minutes"
    const val KEY_MAX_TOKENS = "agent_loop_max_tokens"

    /** 默认轮次 100。 */
    const val DEFAULT_MAX_TURNS = 100

    /** 默认时长 30 分钟。 */
    const val DEFAULT_MAX_DURATION_MINUTES = 30

    /** 默认 token 200k。 */
    const val DEFAULT_MAX_TOKENS = 200_000

    /** 轮次合法范围 1..500（500 只是钳制上限，不是默认值）。 */
    const val MIN_TURNS = 1
    const val MAX_TURNS_LIMIT = 500

    /** 时长合法范围 1..240 分钟。 */
    const val MIN_DURATION_MINUTES = 1
    const val MAX_DURATION_MINUTES_LIMIT = 240

    /** token 合法范围 10k..1M。 */
    const val MIN_TOKENS = 10_000
    const val MAX_TOKENS_LIMIT = 1_000_000

    val DEFAULT = Budget(
        maxTurns = DEFAULT_MAX_TURNS,
        maxDurationMs = DEFAULT_MAX_DURATION_MINUTES * 60_000L,
        maxTokens = DEFAULT_MAX_TOKENS.toLong(),
    )

    data class Budget(
        val maxTurns: Int,
        val maxDurationMs: Long,
        val maxTokens: Long,
    )

    /** 哪一个维度先到顶。 */
    enum class LimitHit {
        TURNS,
        TIME,
        TOKENS,
    }

    /**
     * 纯函数：按当前用量判断是否到顶。turnsUsed 是已完成的轮次数
     * （循环内 turn 从 0 数，调用方传 turn 即可——turn == maxTurns 时
     * 循环上界本身已拦住，这里主要用于时间 / token 的轮首检查）。
     */
    fun check(
        budget: Budget,
        turnsUsed: Int,
        elapsedMs: Long,
        tokensUsed: Long,
    ): LimitHit? = when {
        turnsUsed >= budget.maxTurns -> LimitHit.TURNS
        elapsedMs >= budget.maxDurationMs -> LimitHit.TIME
        tokensUsed >= budget.maxTokens -> LimitHit.TOKENS
        else -> null
    }

    /** 读配置；缺失 / 越界时用默认值 / 钳制，不抛错。 */
    fun load(context: Context): Budget {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return fromValues(
            turns = if (prefs.contains(KEY_MAX_TURNS)) prefs.getInt(KEY_MAX_TURNS, DEFAULT_MAX_TURNS) else null,
            durationMinutes = if (prefs.contains(KEY_MAX_DURATION_MINUTES)) prefs.getInt(KEY_MAX_DURATION_MINUTES, DEFAULT_MAX_DURATION_MINUTES) else null,
            tokens = if (prefs.contains(KEY_MAX_TOKENS)) prefs.getInt(KEY_MAX_TOKENS, DEFAULT_MAX_TOKENS) else null,
        )
    }

    /** [load] 的纯逻辑部分：单元测试不依赖 Android 可直接调这个。 */
    fun fromValues(turns: Int?, durationMinutes: Int?, tokens: Int?): Budget = Budget(
        maxTurns = (turns ?: DEFAULT_MAX_TURNS).coerceIn(MIN_TURNS, MAX_TURNS_LIMIT),
        maxDurationMs = ((durationMinutes ?: DEFAULT_MAX_DURATION_MINUTES).coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES_LIMIT) * 60_000L),
        maxTokens = (tokens ?: DEFAULT_MAX_TOKENS).coerceIn(MIN_TOKENS, MAX_TOKENS_LIMIT).toLong(),
    )

    /** 到顶时给用户看的中文提示（写进 inline error，可 Resume 继续）。 */
    fun userMessage(hit: LimitHit, budget: Budget, turnsUsed: Int, elapsedMs: Long, tokensUsed: Long): String = when (hit) {
        LimitHit.TURNS -> "已达到本轮预算上限：$turnsUsed 轮（上限 ${budget.maxTurns} 轮），已暂停以防失控。" +
            "点「继续」可接着做，或发新消息重新开始。"
        LimitHit.TIME -> "已达到本轮预算上限：已跑 ${elapsedMs / 60_000} 分钟（上限 ${budget.maxDurationMs / 60_000} 分钟），已暂停以防失控。" +
            "点「继续」可接着做，或发新消息重新开始。"
        LimitHit.TOKENS -> "已达到本轮预算上限：已用约 $tokensUsed token（上限 ${budget.maxTokens}），已暂停以防失控。" +
            "点「继续」可接着做，或发新消息重新开始。"
    }

    /** 到顶时的日志行（与 stop-diag 的 turn-cap 行并列）。 */
    fun logLine(hit: LimitHit, budget: Budget, turnsUsed: Int, elapsedMs: Long, tokensUsed: Long): String =
        "[AgentTurnBudget] hit=$hit turns=$turnsUsed/${budget.maxTurns} " +
            "elapsedMs=$elapsedMs/${budget.maxDurationMs} tokens=$tokensUsed/${budget.maxTokens}"
}
