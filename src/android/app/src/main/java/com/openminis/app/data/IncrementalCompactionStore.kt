package com.openminis.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 增量 / 分段压缩的状态（001 P0-2）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Room / Context，
 * 持久化由调用方负责：把 [toJson] 的字符串存到现有的会话存储
 * （Room / DataStore / 文件均可），下次用 [fromJson] 读回。
 * 解析失败返回空状态，永不抛异常——压缩状态丢了可以重建，
 * 不能因此卡住会话。
 *
 * 为什么需要它（已核实）：
 * 现在的压缩每次都是“全量旧段 → 一次大摘要”，同一段会被反复
 * 摘要，且输入量随会话变长而变长。改成：每次只压“最旧的、
 * 还没压过的”一段（默认 25 条消息），结果追加到滚动摘要，
 * 下次只压下一段。摘要封顶 1,200 tokens，超了就先压摘要本身
 * （只保留 facts + 摘要的后半段），不再重算全量历史。
 *
 * 段的划分：
 * - 按消息下标切分，不按轮次——轮次划分要读
 *   [com.openminis.app.ui.chat.ContextTrimPlanner.iterations]，
 *   那个函数是 internal，本文件不依赖它。
 * - 受保护的尾部（默认最后 12 条消息，约 3 轮）永远不进段，
 *   由调用方在传 `totalMessages` 之前先扣掉，或由
 *   [selectNextSegment] 的 `keepRecentMessages` 参数扣掉。
 * - 段 id = `seg:<start>-<end>:<hash>`，hash 是内容长度 +
 *   `String.hashCode()`（JVM 规范保证确定性），同一段内容不变
 *   则 id 不变，重复压缩可直接跳过。
 */
object IncrementalCompactionStore {

    /** 每段最多多少条消息。默认 25 条，约 20–30 轮的一半，够小。 */
    const val SEGMENT_MESSAGES = 25

    /** 滚动摘要的 token 封顶。默认 1,200。 */
    const val MAX_SUMMARY_TOKENS = 1_200

    /** 滚动摘要里保留的关键事实最多多少条。默认 20 条。 */
    const val MAX_FACTS = 20

    data class Segment(
        val id: String,
        val startIndex: Int,
        val endIndexExclusive: Int,
        val contentHash: String,
        val summary: String = "",
        val facts: List<String> = emptyList(),
        val compressedAtMs: Long = 0L,
    )

    data class RollingSummary(
        val text: String = "",
        val facts: List<String> = emptyList(),
        val tokenEstimate: Int = 0,
        val segmentIds: List<String> = emptyList(),
    ) {
        val isEmpty: Boolean get() = text.isBlank() && facts.isEmpty()
    }

    /** 内容 hash：长度 + hashCode，跨进程确定，够做“同一段”判断。 */
    fun contentHash(text: String): String =
        "${text.length}:${text.hashCode().toString(16)}"

    fun segmentId(startIndex: Int, endIndexExclusive: Int, hash: String): String =
        "seg:$startIndex-$endIndexExclusive:$hash"

    /**
     * 选下一段：最旧的、还没压过的段。
     *
     * @param totalMessages 当前历史总条数（调用方已把受保护尾部算在内，
     *   这里用 [keepRecentMessages] 再扣一次，双重保险）。
     * @param alreadyCompressed 已压过的段（按 id 判断）。
     * @param hashForRange 给出 [start, end) 的内容 hash，调用方用
     *   该段消息拼出来的文本算（见 FastCompaction.segmentText）。
     * @return 下一段，或 null（没有可压的段：历史太短，或都压过了）。
     */
    fun selectNextSegment(
        totalMessages: Int,
        keepRecentMessages: Int = 12,
        alreadyCompressed: List<Segment> = emptyList(),
        hashForRange: (Int, Int) -> String,
    ): Segment? {
        val compressibleEnd = (totalMessages - keepRecentMessages).coerceAtLeast(0)
        if (compressibleEnd <= 0) return null
        val compressedIds = alreadyCompressed.map { it.id }.toSet()
        var start = 0
        while (start < compressibleEnd) {
            val end = minOf(start + SEGMENT_MESSAGES, compressibleEnd)
            val hash = hashForRange(start, end)
            val id = segmentId(start, end, hash)
            if (id !in compressedIds) {
                return Segment(id = id, startIndex = start, endIndexExclusive = end, contentHash = hash)
            }
            start = end
        }
        return null
    }

    /**
     * 把一段的摘要追加到滚动摘要，并做封顶。
     *
     * @param estimateTokens 估 token 的函数，调用方传
     *   `ContextSizeMeter::estimateTokens`（不要在这里再写一个估算器）。
     * 封顶策略：facts 永远全留（最多 [MAX_FACTS] 条，去重、保序）；
     * 自由文本超了就只留后半段（最近的摘要更相关），并在开头加
     * `[earlier summary trimmed]` 标记，不静默丢信息。
     */
    fun appendSummary(
        rolling: RollingSummary,
        segment: Segment,
        summaryText: String,
        facts: List<String>,
        estimateTokens: (String) -> Int,
    ): RollingSummary {
        val mergedFacts = (rolling.facts + facts)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_FACTS)
        val mergedText = listOf(rolling.text, summaryText)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
        val cappedText = capText(mergedText, estimateTokens)
        return RollingSummary(
            text = cappedText,
            facts = mergedFacts,
            tokenEstimate = estimateTokens(cappedText),
            segmentIds = (rolling.segmentIds + segment.id).distinct(),
        )
    }

    private fun capText(text: String, estimateTokens: (String) -> Int): String {
        if (estimateTokens(text) <= MAX_SUMMARY_TOKENS) return text
        // 按比例截后半段，最多试 3 次，避免反复估算的开销。
        var kept = text
        repeat(3) {
            val cut = kept.length / 2
            if (cut <= 0) return "[earlier summary trimmed]"
            kept = kept.substring(kept.length - cut)
            if (estimateTokens(kept) <= MAX_SUMMARY_TOKENS) {
                return "[earlier summary trimmed]\n\n$kept"
            }
        }
        return "[earlier summary trimmed]\n\n" + kept.takeLast(2_000)
    }

    // ── 持久化（org.json，调用方只存一个字符串） ──

    fun toJson(rolling: RollingSummary, segments: List<Segment>): String {
        val root = JSONObject()
        root.put("v", 1)
        root.put("text", rolling.text)
        root.put("facts", JSONArray(rolling.facts))
        root.put("tokenEstimate", rolling.tokenEstimate)
        root.put("segmentIds", JSONArray(rolling.segmentIds))
        val arr = JSONArray()
        for (s in segments) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("start", s.startIndex)
            o.put("end", s.endIndexExclusive)
            o.put("hash", s.contentHash)
            o.put("summary", s.summary)
            o.put("facts", JSONArray(s.facts))
            o.put("at", s.compressedAtMs)
            arr.put(o)
        }
        root.put("segments", arr)
        return root.toString()
    }

    fun fromJson(json: String): Pair<RollingSummary, List<Segment>> {
        return runCatching {
            val root = JSONObject(json)
            if (root.optInt("v", 1) != 1) return Pair(RollingSummary(), emptyList())
            val rolling = RollingSummary(
                text = root.optString("text", ""),
                facts = root.optJSONArray("facts")?.let { a ->
                    List(a.length()) { i -> a.optString(i) }.filter { it.isNotEmpty() }
                } ?: emptyList(),
                tokenEstimate = root.optInt("tokenEstimate", 0),
                segmentIds = root.optJSONArray("segmentIds")?.let { a ->
                    List(a.length()) { i -> a.optString(i) }.filter { it.isNotEmpty() }
                } ?: emptyList(),
            )
            val segments = root.optJSONArray("segments")?.let { arr ->
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    Segment(
                        id = o.optString("id"),
                        startIndex = o.optInt("start"),
                        endIndexExclusive = o.optInt("end"),
                        contentHash = o.optString("hash"),
                        summary = o.optString("summary", ""),
                        facts = o.optJSONArray("facts")?.let { a ->
                            List(a.length()) { j -> a.optString(j) }.filter { it.isNotEmpty() }
                        } ?: emptyList(),
                        compressedAtMs = o.optLong("at", 0L),
                    )
                }.filter { it.id.isNotEmpty() }
            } ?: emptyList()
            Pair(rolling, segments)
        }.getOrElse { Pair(RollingSummary(), emptyList()) }
    }
}
