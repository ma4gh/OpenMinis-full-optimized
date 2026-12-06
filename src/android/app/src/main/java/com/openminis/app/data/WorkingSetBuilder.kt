package com.openminis.app.data

/**
 * 发请求前建 working set：只把“用得上”的历史发给模型（006，智能度第 4 项）。
 *
 * 背景（001 审计结论，未再核实 1.15 源码细节）：
 * 对话一长就把全量历史塞进请求，又贵又慢，还是 001 压缩
 * “有时 10 分钟+”的诱因之一。正确做法是发前先建一个
 * working set：滚动摘要 + 最近 N 轮完整 + 中间只留占位。
 *
 * 规则（写死在 build() 里，调用方只传参数，不参与取舍）：
 * 1. 滚动摘要（rollingSummary）永远在最前，永不丢。
 * 2. 最近 recentKeep 条消息完整保留（默认 10 条≈ 5 轮）。
 * 3. 中间旧段不直接删，而是留一条摘要占位消息
 *    （role="system"，标明省略了多少条），模型知道“中间
 *    有东西被省了”，而不是以为对话就是从最近轮开始的。
 * 4. tool_use / tool_result 必须成对保留：
 *    - 孤儿 tool_result（前面没有配对的 tool_use）直接丢弃，
 *      发给模型会 400（多数 provider 要求 tool_result 必须
 *      跟在 tool_use 后面）。
 *    - 最近窗口里有一条 tool_result，窗口要向前扩到配对的
 *      tool_use，不能把 tool_use 截在窗口外。
 * 5. 超预算时先丢最旧的非最近轮消息；摘要和最近轮绝不丢。
 *    最近轮内部也超预算时，从最旧的最近轮消息开始丢，但
 *    最后一条消息（当前这次用户请求）永远保留；此时
 *    WorkingSet.overBudget = true，调用方应再触发一次
 *    001 的 trimOnly / 压缩，而不是继续硬发。
 *
 * 风险：
 * - estimateTokens 是调用方传入的估算函数（字符数/4 之类），
 *   不是真实 tokenizer；预算只是近似，provider 侧仍可能
 *   报上下文溢出，调用方要接住溢出走 003 ToolRetryPolicy
 *   的 RETRY_AFTER_TRIM 分支。
 * - Message.role 沿用调用方已有的字符串（"user" /
 *   "assistant" / "tool" / "system"），本文件不另造枚举，
 *   避免和 1.15 的消息类型对不上。
 *
 * 未核实点：
 * - 1.15 实际的消息类型名、tool_call_id 字段名、滚动摘要
 *   的存放位置均未核实——调用方按实际名字做映射（见
 *   006 README 的伪代码），不要直接照搬字段名。
 * - recentKeep 默认 10、占位文案、预算默认值都只是建议值，
 *   接入时按 001 的实测 token 数再调。
 */
object WorkingSetBuilder {

    /** 一条消息。toolCallId 只在 assistant 的 tool_use 上有值；toolResultFor 只在 tool 的 tool_result 上有值。 */
    data class Message(
        val role: String,
        val text: String,
        val toolCallId: String? = null,
        val toolResultFor: String? = null,
    )

    /** build() 的返回：摘要 + 要发的消息 + 本次丢了多少条。 */
    data class WorkingSet(
        /** 滚动摘要原文（调用方发请求时把它拼在 system prompt 前或最前一条消息里）。 */
        val summary: String?,
        /** 要发的消息：占位消息（如果有）+ 最近轮，顺序与原文一致。 */
        val messages: List<Message>,
        /** 本次被丢弃的消息条数（孤儿 tool_result + 超预算丢弃的都算）。 */
        val droppedCount: Int,
        /** 中间旧段是否被折成了一条占位消息。 */
        val hasOmittedPlaceholder: Boolean,
        /** 即使只剩最后一条消息仍超预算。调用方应触发压缩/裁剪，不要硬发。 */
        val overBudget: Boolean,
    )

    /** 最近保留的默认条数：10 条 ≈ 5 轮问答。 */
    const val DEFAULT_RECENT_KEEP = 10

    /**
     * @param rollingSummary 滚动摘要，可空；为空时不留空段。
     * @param allMessages 全量历史，按时间升序。
     * @param recentKeep 最近保留几条，默认 10。
     * @param budgetTokens 本次请求给历史留的 token 预算（不含 system prompt 和预留输出）。
     * @param estimateTokens 调用方提供的单条消息 token 估算。
     */
    fun build(
        rollingSummary: String?,
        allMessages: List<Message>,
        recentKeep: Int = DEFAULT_RECENT_KEEP,
        budgetTokens: Int,
        estimateTokens: (Message) -> Int,
    ): WorkingSet {
        // 第 1 步：丢孤儿 tool_result。配对只认“前面出现过”的 tool_use。
        val seenToolUseIds = mutableSetOf<String>()
        val paired = ArrayList<Message>(allMessages.size)
        var dropped = 0
        for (msg in allMessages) {
            if (msg.toolCallId != null) seenToolUseIds.add(msg.toolCallId)
            if (msg.toolResultFor != null && msg.toolResultFor !in seenToolUseIds) {
                dropped++ // 孤儿 tool_result：发给模型会 400，直接丢。
                continue
            }
            paired.add(msg)
        }
        if (paired.isEmpty()) {
            return WorkingSet(
                summary = rollingSummary?.takeIf { it.isNotBlank() },
                messages = emptyList(),
                droppedCount = dropped,
                hasOmittedPlaceholder = false,
                overBudget = false,
            )
        }

        // 第 2 步：最近窗口。窗口里有 tool_result 就向前扩到配对的 tool_use。
        var windowStart = maxOf(0, paired.size - recentKeep)
        val windowToolIds = paired.subList(windowStart, paired.size)
            .mapNotNull { it.toolResultFor }.toSet()
        if (windowToolIds.isNotEmpty()) {
            for (i in windowStart - 1 downTo 0) {
                val id = paired[i].toolCallId
                if (id != null && id in windowToolIds) windowStart = i
            }
        }
        val recent = paired.subList(windowStart, paired.size)
        val middleCount = windowStart // 被折叠的旧段条数。
        dropped += middleCount

        // 第 3 步：预算。先算占位 + 最近轮；超了就从最近轮最旧处开始丢，
        // 但最后一条（当前请求）永远保留，摘要也永远保留。
        val placeholder = if (middleCount > 0) {
            Message(
                role = "system",
                text = "[已省略 $middleCount 条旧消息，内容见上方滚动摘要；不要向用户提及省略细节]",
            )
        } else {
            null
        }
        val kept = ArrayList<Message>(recent.size + 1)
        if (placeholder != null) kept.add(placeholder)
        kept.addAll(recent)

        fun totalTokens(list: List<Message>): Int {
            var total = 0
            for (m in list) total += estimateTokens(m)
            return total
        }
        var overBudget = false
        var total = totalTokens(kept)
        // 可丢的下标：占位消息绝不丢；最后一条绝不丢。
        var dropIndex = if (placeholder != null) 1 else 0
        while (total > budgetTokens && dropIndex < kept.size - 1) {
            val candidate = kept[dropIndex]
            // 候选的配对另一半如果是最后一条消息，就跳过这条、试下一条，
            // 宁可超预算上报，也不能把最后一条（当前请求）连带丢掉。
            val partners = findOrphanedPartners(kept, candidate)
            if (partners.any { it === kept.last() }) {
                dropIndex++
                continue
            }
            val removed = kept.removeAt(dropIndex)
            total -= estimateTokens(removed)
            dropped++
            // 丢了一条 tool_result 必须把配对的 tool_use 一起丢，
            // 否则剩下孤儿 tool_use；反之丢 tool_use 也要连带结果。
            for (partner in partners) {
                kept.remove(partner)
                total -= estimateTokens(partner)
                dropped++
            }
        }
        if (total > budgetTokens) overBudget = true // 只剩最后一条仍超：如实上报，不硬丢。

        return WorkingSet(
            summary = rollingSummary?.takeIf { it.isNotBlank() },
            messages = kept,
            droppedCount = dropped,
            hasOmittedPlaceholder = placeholder != null,
            overBudget = overBudget,
        )
    }

    /**
     * 在 kept 里找 removed 被丢弃后会落单的配对另一半（可能多条：
     * 一个 tool_use 可能对应多条 tool_result）。
     * removed 是 tool_result 时找它的 tool_use（仅当没有别的
     * tool_result 还配着它）；是 tool_use 时找它全部的 tool_result。
     */
    private fun findOrphanedPartners(kept: List<Message>, removed: Message): List<Message> {
        val targetId = removed.toolResultFor ?: removed.toolCallId ?: return emptyList()
        val isResult = removed.toolResultFor != null
        if (isResult) {
            val use = kept.firstOrNull { it.toolCallId == targetId } ?: return emptyList()
            // 注意：removed 本身还在 kept 里，判断时要把它排除在外。
            val stillPaired = kept.any { it !== use && it !== removed && it.toolResultFor == targetId }
            return if (stillPaired) emptyList() else listOf(use)
        }
        return kept.filter { it.toolResultFor == targetId }
    }
}
