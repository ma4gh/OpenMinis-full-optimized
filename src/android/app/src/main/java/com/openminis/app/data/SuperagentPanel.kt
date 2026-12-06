package com.openminis.app.data

/**
 * dsh-superagent 面板规则直接移植（006，docs/005-panel.md）。
 *
 * 来源：deepseek-ai/dsh-superagent-prototype，MIT，
 * https://github.com/deepseek-ai/dsh-superagent-prototype/blob/main/docs/005-panel.md
 * 只读网页核对，2026-12-05。研究原型，仅供参考。MIT 许可允许
 * 复制/修改，归属见 006 根目录的 THIRD_PARTY_NOTICES.md。
 *
 * 移植方式：三个问题、标签顺序、面板原则原文直译成 Kotlin，
 * 只改平台适配的部分。
 *
 * 原文三个问题（005 Three questions），按顺序，照搬：
 * 1. Does anything need me now?（有什么现在就需要我？）
 * 2. Is the system healthy and doing the right things?（系统健康、
 *    在做对的事吗？）
 * 3. What is the history of one piece of work, from Trigger through
 *    Eval to Ticket?（一件事从触发到评估到工单的历史是什么？）
 *
 * 原文标签顺序（005 Tabs），照搬：Overview、Source、Trigger、Eval、
 * Execution、Settings。Overview 先列需要行动的 Ticket、系统问题、
 * 24 小时活动数和执行器负载；每块链接到详情页。
 *
 * 原文原则（005 Principles），照搬：
 * 1. Focus on what matters：每个元素回答三个问题之一，否则删掉；
 *    数字只有在改变监督者做法时才出现。
 * 2. Precise definitions：分类有可检查的定义，互斥且覆盖所有情况；
 *    标签说“等谁、需要什么”，不说内部状态码。
 * 3. One place per concept：Source 的状态在 Source；Thread 和 Trigger
 *    在 Trigger；Decision 在 Eval；Ticket 在 Execution。
 * 4. Domain structure：面板用领域术语；内部标识只出现在折叠详情里。
 * 5. Honest state：数字等于它链接的列表长度；没有状态自相矛盾。
 * 6. Quiet by default：健康状态不占额外空间；问题必须可行动；
 *    需要人的行直接给出操作；破坏性操作要确认。
 * 7. Consistent controls：同一信息在各处看起来一样。
 *
 * 平台适配（只改了这些）：
 * - dsh 的面板是 DeepSeek Harness Web 侧栏里的多标签页；手机端
 *   没有 Web 面板，对应的是：会话内一张“等你确认”卡片（Overview）
 *   + 设置里一页“需要注意的事”清单（其余标签折叠进详情）。
 * - 标签名保留英文原名，界面文案由调用方按手机端习惯写中文；
 *   本文件只定顺序和规则，不定文案。
 */
object SuperagentPanel {

    /** 面板要回答的三个问题，按顺序。 */
    enum class Question { NEEDS_ME_NOW, IS_SYSTEM_HEALTHY, WHAT_IS_HISTORY }

    fun questionsInOrder(): List<Question> = listOf(
        Question.NEEDS_ME_NOW,
        Question.IS_SYSTEM_HEALTHY,
        Question.WHAT_IS_HISTORY,
    )

    /** 标签顺序（原文）。 */
    enum class Tab { OVERVIEW, SOURCE, TRIGGER, EVAL, EXECUTION, SETTINGS }

    fun tabsInOrder(): List<Tab> = listOf(
        Tab.OVERVIEW,
        Tab.SOURCE,
        Tab.TRIGGER,
        Tab.EVAL,
        Tab.EXECUTION,
        Tab.SETTINGS,
    )

    /** Overview 的排序：需要人行动的在前，其次系统问题，最后健康状态。 */
    data class OverviewRow(
        val id: String,
        /** true = 需要人现在行动；false = 系统问题 / 健康信息。 */
        val needsPersonNow: Boolean,
        val isSystemProblem: Boolean = false,
        val createdAtMs: Long = 0L,
    )

    fun sortOverview(rows: List<OverviewRow>): List<OverviewRow> =
        rows.sortedWith(
            compareByDescending<OverviewRow> { it.needsPersonNow }
                .thenByDescending { it.isSystemProblem }
                .thenBy { it.createdAtMs },
        )

    /**
     * 诚实状态：数字必须等于它链接的列表长度。调用方传数字和列表长度，
     * 不一致返回 false，面板不应显示这个数字。
     */
    fun countMatchesList(countShown: Int, listSize: Int): Boolean = countShown == listSize
}
