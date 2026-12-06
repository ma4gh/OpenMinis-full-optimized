package com.openminis.app.data

/**
 * 记忆分层 + 预算（003，智能度第 5 项）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 MemoryRepository——
 * 那个类的完整 API 本次没核实，所以这里只做“给定一批记忆，
 * 选哪些、选多少注入”的纯函数，调用方把现有的记忆条目
 * 映射成 [MemoryItem] 传进来。
 *
 * 背景（已核实，Issue #181）：
 * `memory.enabled` 只有一个布尔值，没有 token 预算，也没有
 * 结构。记忆注入多少不可控，关键信息会被淹没。
 *
 * 规则：
 * - 分层：TODO > FACT = DECISION > PREFERENCE（权重见
 *   [kindWeight]）。待办最不能丢，偏好最可以丢。
 * - 预算：默认 3,000 tokens，调用方可按窗口调。超预算就按
 *   分数从高到低取，取满即止，不截断单条（截断一半的记忆
 *   比没有更误导）。
 * - 相关性：按查询关键词重叠加分。关键词从当前用户消息里
 *   取（[extractKeywords]），长度 ≥ 2 的词，去重、小写。
 * - 返回顺序就是注入顺序（分数高在前），调用方不要再重排。
 */
object LayeredMemory {

    /** 默认记忆注入预算。3,000 tokens。 */
    const val DEFAULT_BUDGET_TOKENS = 3_000

    enum class Kind { FACT, TODO, DECISION, PREFERENCE }

    data class MemoryItem(
        val id: String,
        val kind: Kind,
        val text: String,
        val createdAtMs: Long = 0L,
    )

    fun kindWeight(kind: Kind): Double = when (kind) {
        Kind.TODO -> 1.2
        Kind.FACT -> 1.0
        Kind.DECISION -> 1.0
        Kind.PREFERENCE -> 0.8
    }

    /** 从查询文本里取关键词：按非字母/数字切分，长度 ≥ 2，去重。 */
    fun extractKeywords(query: String): Set<String> =
        query.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .toSet()

    private fun score(item: MemoryItem, keywords: Set<String>): Double {
        if (keywords.isEmpty()) return kindWeight(item.kind)
        val text = item.text.lowercase()
        val hits = keywords.count { it in text }
        return kindWeight(item.kind) * (1.0 + hits * 0.5)
    }

    /**
     * 按分数选记忆，直到预算用完。
     *
     * @param estimateTokens 估 token 的函数，调用方传
     *   `ContextSizeMeter::estimateTokens`，不要在这里再写估算器。
     */
    fun select(
        items: List<MemoryItem>,
        query: String,
        budgetTokens: Int = DEFAULT_BUDGET_TOKENS,
        estimateTokens: (String) -> Int,
    ): List<MemoryItem> {
        if (items.isEmpty() || budgetTokens <= 0) return emptyList()
        val keywords = extractKeywords(query)
        val ranked = items
            .filter { it.text.isNotBlank() }
            .sortedWith(
                compareByDescending<MemoryItem> { score(it, keywords) }
                    .thenByDescending { it.createdAtMs },
            )
        val out = mutableListOf<MemoryItem>()
        var used = 0
        for (item in ranked) {
            val cost = estimateTokens(item.text)
            if (cost <= 0) continue
            if (used + cost > budgetTokens) continue
            out += item
            used += cost
        }
        return out
    }
}
