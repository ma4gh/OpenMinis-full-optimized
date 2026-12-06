package com.openminis.app.data

/**
 * 需要人工确认的注意力队列（006，借鉴 dsh-superagent-prototype
 * 000/003/004/005）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架，
 * 可在 JVM 单元测试里直接跑。
 *
 * 来源（只读网页核对，2026-12-05）：
 * deepseek-ai/dsh-superagent-prototype，MIT，docs/000-philosophy.md、
 * docs/003-execution.md、docs/004-prompts.md、docs/005-panel.md。
 * 只借鉴思路和结构，没有照搬任何 TypeScript 代码。
 *
 * 借鉴的核心思想（原文）：
 * - 面板只回答三个问题，按顺序：有什么现在就需要我？系统健康吗？
 *   一件事从触发到结束的历史是什么？健康状态不占地方。
 * - 工单阶段按“等谁”分：person（等人工：投递失败 / 等答案 /
 *   等评审 / 受阻 / 失败）优先于 working / idle；一个阶段的
 *   含义是“它在等谁、需要什么”，不是内部状态码。
 * - 执行器通过结构化的 human_action 问人：一次只问一个具体问题，
 *   已授权的工作可以同时继续；人的暂停在跟进、新会话、重启后
 *   仍然有效，自动反馈绝不恢复被暂停的工作。
 * - 报告要诚实：草稿标未完成，失败就报失败，绝不绕过限制来
 *   避免提问；PR 打开不等于就绪，没有真实截图的 UI 改动不算就绪。
 * - 消息只在人必须行动或能用上结果时发：结果可评审/可用、需要
 *   决策或资源、或工作无法完成；聊天消息默认一句话。
 * - 停止看影响不看努力：本地改动做到可评审的结果为止；需要
 *   设计决策的改动停下来问一个清楚的问题。
 *
 * 落到 OpenMinis（手机端个人 Agent）的映射：
 * - dsh 的 Panel（Overview 先列等人的事）→ OpenMinis 的“等你确认”
 *   清单：一个会话里所有等人工的问题排前面，健康状态不占地方。
 * - dsh 的 Attention（结构化问题）→ 本文件的 Attention：一次
 *   一个具体问题，带选项，问完就等答案；已授权的步骤可以继续跑，
 *   不用全停。
 * - dsh 的 Report（progress / waiting / ready / blocked / failed /
 *   dropped）→ 本文件的 ReportKind：子代理/多步任务的状态用这
 *   六种，不用自由文本猜“是不是在等人”。
 * - dsh 的“人的暂停一直有效”→ 本文件的 paused 标志：用户说停，
 *   后续跟进、重启都不能自动恢复，只有用户本人能解除。
 *
 * 不适用（不要照搬）：
 * - dsh 的 Panel 是 Web 端多标签页（Overview / Source / Trigger /
 *   Eval / Execution / Settings）；手机端没有 Web 面板，对应的是
 *   会话内的一张“等你确认”卡片 + 设置里的一页清单。
 * - dsh 的 Ticket / PR / 合并规则是团队协作概念；个人手机上没有
 *   PR，ready 在这里的意思是“结果可交付给用户看”，不是“可合并”。
 */
object AttentionQueue {

    /** 一条需要人工确认的问题：一次只问一个具体问题，带选项。 */
    data class Attention(
        val id: String,
        val question: String,
        val options: List<String> = emptyList(),
        /** 问出后，已授权的工作是否可以继续（默认可以，不全停）。 */
        val authorizedWorkMayContinue: Boolean = true,
        val createdAtMs: Long = 0L,
    )

    /** 任务报告的六种状态（照 dsh 的 Report，不用自由文本猜）。 */
    enum class ReportKind { PROGRESS, WAITING, READY, BLOCKED, FAILED, DROPPED }

    /** 工单阶段：等谁。person 优先于 working / idle。 */
    enum class Stage { PERSON_ANSWER, PERSON_REVIEW, PERSON_BLOCKED, WORKING_QUEUED, WORKING, IDLE }

    /** 由最新报告推导阶段：先匹配等人的行，再匹配工作行。 */
    fun stageOf(
        latestReport: ReportKind?,
        hasUnansweredAttention: Boolean,
        hasAssignmentRunning: Boolean,
    ): Stage {
        if (hasUnansweredAttention) return Stage.PERSON_ANSWER
        return when (latestReport) {
            ReportKind.READY -> Stage.PERSON_REVIEW
            ReportKind.BLOCKED, ReportKind.FAILED -> Stage.PERSON_BLOCKED
            ReportKind.WAITING -> Stage.IDLE
            ReportKind.DROPPED -> Stage.IDLE
            ReportKind.PROGRESS -> if (hasAssignmentRunning) Stage.WORKING else Stage.WORKING_QUEUED
            null -> if (hasAssignmentRunning) Stage.WORKING else Stage.WORKING_QUEUED
        }
    }

    /** 等人的问题排前面：先按有没有未答问题，再按创建时间。 */
    fun sortForPanel(
        items: List<Attention>,
        answeredIds: Set<String>,
    ): List<Attention> =
        items.sortedWith(
            compareBy<Attention> { it.id in answeredIds }
                .thenBy { it.createdAtMs },
        )

    /** 诚实报告：一句话状态，草稿标未完成，失败就报失败。 */
    fun honestSummary(kind: ReportKind, isDraft: Boolean, detail: String): String {
        val draftMark = if (isDraft) "（草稿，未完成）" else ""
        return when (kind) {
            ReportKind.PROGRESS -> "进行中$draftMark：$detail"
            ReportKind.WAITING -> "等待触发$draftMark：$detail"
            ReportKind.READY -> "已就绪$draftMark：$detail"
            ReportKind.BLOCKED -> "受阻：$detail"
            ReportKind.FAILED -> "失败：$detail"
            ReportKind.DROPPED -> "无需处理：$detail"
        }
    }
}
