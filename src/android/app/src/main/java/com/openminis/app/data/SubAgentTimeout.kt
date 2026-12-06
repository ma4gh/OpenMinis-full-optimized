package com.openminis.app.data

/**
 * 子代理超时汇总（003，智能度第 6 项）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 AgentJobRegistry——
 * 那个类的完整 API 本次没核实（只确认了它在
 * `agent/jobs/AgentJobRegistry.kt`，以及终止记录在
 * `SubAgentTerminationStore`），所以这里只做“给定一批子代理
 * 结果，哪些算超时、怎么汇总”的纯函数。
 *
 * 背景：
 * 子代理结果回来晚、汇总时丢上下文；主会话空等到全部回来，
 * 超时的那个拖住整轮。改成：到截止时间就汇总已有的，
 * 超时的给一行“超时 + 已有部分输出”，不要空等、不要丢弃
 * 已经回来的部分结果。
 *
 * 调用方约定（见 003 README）：
 * - 每个子代理任务启动时记一个 deadline（启动时间 + 超时），
 *   超时时间建议 120 秒，调用方可按任务调。
 * - 到 deadline 还没回来的，状态记 TIMED_OUT，不要再等；
 *   已经回来的（COMPLETED / PARTIAL / FAILED）按原样汇总。
 * - 汇总文本每 agent 最多 500 字，超了截断并标注，避免汇总
 *   本身又把上下文撑爆。
 */
object SubAgentTimeout {

    /** 子代理默认超时。120 秒。 */
    const val DEFAULT_TIMEOUT_MS = 120_000L

    /** 每 agent 在汇总里最多多少字。500 字。 */
    const val MAX_CHARS_PER_AGENT = 500

    enum class Status { COMPLETED, PARTIAL, TIMED_OUT, FAILED, RUNNING }

    data class SubAgentResult(
        val id: String,
        val status: Status,
        /** 该 agent 的产出（摘要或全文，调用方已截断过也可以）。 */
        val output: String = "",
        val elapsedMs: Long = 0L,
    )

    data class Collection(
        val ready: List<SubAgentResult>,
        val timedOut: List<SubAgentResult>,
        val stillRunning: List<SubAgentResult>,
    )

    /**
     * 按截止时间分流。RUNNING 且已过 deadline 的算 TIMED_OUT，
     * RUNNING 且没过 deadline 的算 stillRunning。
     */
    fun collect(
        results: List<SubAgentResult>,
        deadlineMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Collection {
        val ready = mutableListOf<SubAgentResult>()
        val timedOut = mutableListOf<SubAgentResult>()
        val running = mutableListOf<SubAgentResult>()
        for (r in results) {
            when (r.status) {
                Status.COMPLETED, Status.PARTIAL, Status.FAILED -> ready += r
                Status.TIMED_OUT -> timedOut += r
                Status.RUNNING -> if (nowMs >= deadlineMs) {
                    timedOut += r.copy(status = Status.TIMED_OUT)
                } else {
                    running += r
                }
            }
        }
        return Collection(ready, timedOut, running)
    }

    /** 还要不要继续等：还有没到期的在跑，且已经等的时间还没到最小等待。 */
    fun shouldWait(elapsedMs: Long, stillRunning: Int, minWaitMs: Long = 5_000L): Boolean =
        stillRunning > 0 && elapsedMs < minWaitMs

    /**
     * 部分汇总：已回来的全列，超时的列一行说明 + 已有输出。
     * 超时不是“没有结果”，而是“结果不完整”，要让模型知道
     * 哪些还没回来、不要把缺失当成“不存在”。
     */
    fun partialSummary(results: List<SubAgentResult>): String {
        if (results.isEmpty()) return "No sub-agent results yet."
        val sb = StringBuilder()
        sb.append("Sub-agent results (${results.size}):\n")
        for (r in results) {
            val out = r.output.trim().take(MAX_CHARS_PER_AGENT)
            val suffix = if (r.output.length > MAX_CHARS_PER_AGENT) " …(truncated)" else ""
            sb.append("- ${r.id}: ${r.status.name.lowercase()}")
            if (out.isNotEmpty()) sb.append(" — $out$suffix")
            if (r.status == Status.TIMED_OUT) sb.append(" (timed out; result is partial, do not treat missing parts as absent)")
            sb.append('\n')
        }
        return sb.toString().trimEnd()
    }
}
