package com.openminis.app.ui.chat

import com.openminis.app.data.CompactionBudget
import com.openminis.app.data.IncrementalCompactionStore
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * FastCompaction 里不依赖 LLM 的纯函数测试 + trim-only 回落的端到端测试。
 * LLMMessage 的构造范式抄 ContextTrimPlannerTest.kt（CJK 字符在
 * ContextSizeMeter 里按 1 token 计，数字可推算）。
 *
 * 回落契约（生产调用方 ChatViewModel.compactAll 依赖它）：
 *  - 裁剪达标 → TRIM_ONLY，不调模型；
 *  - 摘要返回 null / 空白 / 抛异常 / 超时 → TRIM_ONLY_SUMMARY_FAILED，
 *    返回裁剪版，不抛异常；
 *  - 取消（CancellationException）不吞，直接抛出。
 */
class FastCompactionTest {

    /** 记录落盘调用；行为与真实落盘一致（返回 guest path）。 */
    private class FakeOffloader : ContextTrimPlanner.Offloader {
        override fun offload(content: String, toolId: String, toolName: String): String =
            "/var/minis/offloads/tools/${toolName}_$toolId.txt"
    }

    private fun cjk(n: Int) = "想".repeat(n)

    private fun user(text: String, id: String) =
        LLMMessage(LLMMessage.Role.USER, text, contentParts = listOf(AgentContentPart.Text(text)), dbMessageId = id)

    /** 一轮：assistant（reasoning + 一次工具调用）+ 它的结果载体。 */
    private fun iteration(i: Int, reasoning: Int = 0, result: Int = 50): List<LLMMessage> {
        val id = "call_$i"
        val input = JSONObject().put("command", "echo $i").put("tool_title", "step $i")
        val asst = LLMMessage(
            LLMMessage.Role.ASSISTANT, "",
            contentParts = listOf(AgentContentPart.ToolUse(id, "shell_execute", input)),
            dbMessageId = "a$i",
            reasoningContent = if (reasoning > 0) cjk(reasoning) else null,
        )
        val carrier = LLMMessage(
            LLMMessage.Role.USER, "",
            contentParts = listOf(AgentContentPart.ToolResult(id, "shell_execute", "结".repeat(result))),
            dbMessageId = "r$i",
        )
        return listOf(asst, carrier)
    }

    /**
     * 裁剪压不动的历史：没有 reasoning，小结果缩不动，尾部 3 轮各 9K 字
     * 又受保护（keepRecentIterations=3）。32K 窗口 / 1K fixed 下目标
     * 14_100 tokens，裁剪前后都在 ~31K，必然走摘要分支。
     */
    private fun untrimmableHistory(iterations: Int = 30): List<LLMMessage> {
        val list = mutableListOf<LLMMessage>()
        list += user("请把计划表写完", "u0")
        for (i in 0 until iterations) {
            list += iteration(i, result = if (i >= iterations - 3) 9_000 else 50)
        }
        return list
    }

    private suspend fun compact(
        history: List<LLMMessage>,
        summarizer: (suspend (String) -> String?)? = null,
        budget: CompactionBudget.Budget = CompactionBudget.start(),
        segmentRange: IntRange? = null,
    ) = FastCompaction.compact(
        messages = history,
        window = 32_000,
        fixedTokens = 1_000,
        maxOutputTokens = 16_384,
        policyCompactLine = null,
        rollingSummary = IncrementalCompactionStore.RollingSummary(),
        compressedSegments = emptyList(),
        offloader = FakeOffloader(),
        summarizer = summarizer,
        budget = budget,
        segmentRange = segmentRange,
    )

    @Test
    fun `summary prompt is short and asks for facts`() {
        val prompt = FastCompaction.buildSummaryPrompt(
            segmentText = "user asked to write a file\n[tool file_write]\n",
            rollingSummary = com.openminis.app.data.IncrementalCompactionStore.RollingSummary(),
        )
        assertTrue(prompt.contains("800 tokens"))
        assertTrue(prompt.contains("Put key facts as lines starting with"))
        assertTrue(prompt.length < 3_000)
    }

    @Test
    fun `splitFacts keeps dash lines as facts and rest as text`() {
        val (facts, text) = FastCompaction.splitFacts(
            "- fix login bug\n- file: app/src/Login.kt\nSome free text here.",
        )
        assertEquals(listOf("fix login bug", "file: app/src/Login.kt"), facts)
        assertEquals("Some free text here.", text)
    }

    @Test
    fun `splitFacts with no facts returns empty list`() {
        val (facts, text) = FastCompaction.splitFacts("Just a paragraph, no bullets.")
        assertTrue(facts.isEmpty())
        assertEquals("Just a paragraph, no bullets.", text)
    }

    // ── trim-only 回落 ───────────────────────────────────────────────

    @Test
    fun `trim reaching target returns TRIM_ONLY without calling the summarizer`() = runBlocking {
        // 10 轮各 5K reasoning：L1 清掉 8 轮就到 14_100 目标之下。
        val history = listOf(user("请把计划表写完", "u0")) +
            (0 until 10).flatMap { iteration(it, reasoning = 5_000) }
        var summarizerCalls = 0
        val result = compact(history, summarizer = {
            summarizerCalls++
            "should never be called"
        })
        assertEquals(FastCompaction.Outcome.TRIM_ONLY, result.outcome)
        assertEquals("裁剪达标不调模型", 0, summarizerCalls)
        assertTrue("tokensAfter=${result.tokensAfter}", result.tokensAfter <= 14_100)
        assertTrue(result.tokensAfter < result.tokensBefore)
        assertTrue("trim-only 全程本地操作，目标 < 5s", result.elapsedMs < 5_000)
        // 调用方冻住这份裁剪计划供下次发送复用：重放必须得到同一份历史。
        val replayed = ContextTrimPlanner.apply(history, result.trimState!!, FakeOffloader())
        assertEquals(result.messages, replayed)
    }

    @Test
    fun `summarizer returning null falls back to trim-only without throwing`() = runBlocking {
        val history = untrimmableHistory()
        var summarizerCalls = 0
        val result = compact(history, summarizer = {
            summarizerCalls++
            null
        })
        assertEquals(FastCompaction.Outcome.TRIM_ONLY_SUMMARY_FAILED, result.outcome)
        assertEquals("摘要只调一次", 1, summarizerCalls)
        assertTrue(result.rollingSummary.isEmpty)
        assertTrue(result.compressedSegments.isEmpty())
        assertTrue(result.tokensAfter <= result.tokensBefore)
        assertEquals("回落结果就是 trimOnly 的裁剪版", history, result.messages)
    }

    @Test
    fun `summarizer throwing falls back to trim-only without throwing`() = runBlocking {
        val history = untrimmableHistory()
        val result = compact(history, summarizer = { throw RuntimeException("provider 500") })
        assertEquals(FastCompaction.Outcome.TRIM_ONLY_SUMMARY_FAILED, result.outcome)
        assertEquals("回落结果就是 trimOnly 的裁剪版", history, result.messages)
        assertTrue(result.rollingSummary.isEmpty)
    }

    @Test
    fun `summarizer returning blank falls back to trim-only`() = runBlocking {
        val history = untrimmableHistory()
        val result = compact(history, summarizer = { "   \n" })
        assertEquals(FastCompaction.Outcome.TRIM_ONLY_SUMMARY_FAILED, result.outcome)
        assertEquals("回落结果就是 trimOnly 的裁剪版", history, result.messages)
    }

    @Test
    fun `single-call timeout falls back to trim-only instead of hanging`() = runBlocking {
        val history = untrimmableHistory()
        val result = compact(
            history,
            summarizer = {
                delay(5_000L)
                "too late"
            },
            budget = CompactionBudget.start(singleCallTimeoutMs = 50L),
        )
        assertEquals(FastCompaction.Outcome.TRIM_ONLY_SUMMARY_FAILED, result.outcome)
        assertTrue("50ms 单次超时，不等 5s 的摘要", result.elapsedMs < 5_000)
        assertEquals("回落结果就是 trimOnly 的裁剪版", history, result.messages)
    }

    @Test
    fun `cancellation from the summarizer propagates instead of falling back`() {
        val history = untrimmableHistory()
        try {
            runBlocking {
                compact(history, summarizer = { throw CancellationException("user cancelled") })
            }
            fail("expected CancellationException")
        } catch (e: CancellationException) {
            assertEquals("user cancelled", e.message)
        }
    }

    @Test
    fun `segmentRange restricts the summarized segment and reports global indices`() = runBlocking {
        val history = untrimmableHistory(iterations = 40)
        val result = compact(
            history,
            summarizer = { "- file: a/b.kt\nSummary of early work." },
            segmentRange = 0..40,
        )
        assertEquals(FastCompaction.Outcome.INCREMENTAL_SUMMARY, result.outcome)
        assertEquals("段在 range 内，从全局下标 0 开始", 0, result.segmentStartIndex)
        assertEquals("默认一段 25 条消息", 25, result.segmentEndIndexExclusive)
        assertTrue(result.segmentId!!.startsWith("seg:0-25:"))
        assertEquals(listOf("file: a/b.kt"), result.rollingSummary.facts)
        assertTrue(result.rollingSummary.text.contains("Summary of early work"))
        assertEquals(1, result.compressedSegments.size)
        assertTrue(result.tokensAfter <= result.tokensBefore)
    }

    // ── 新路对旧折半重试的替代：失败只调一次，绝不扇出 ────────────────────
    //
    // 旧路（已删）：失败按 shouldSplitOnError 折半重试，最多 6 次调用、
    // 15 分钟上限；429 / 5xx 也会先扇出再失败。CompactLoopFramingTest 里
    // 测那套行为的用例已随旧函数删除，这三条是新路的等价断言。

    @Test
    fun `a failing summary is attempted exactly once, never split and retried`() = runBlocking {
        // 429 风格的失败：旧路下"不分裂、只调一次"是靠 shouldSplitOnError
        // 保证的；新路下任何失败都只调一次，然后回落 trim-only。
        val history = untrimmableHistory()
        var summarizerCalls = 0
        val result = compact(history, summarizer = {
            summarizerCalls++
            throw RuntimeException("429 rate limited")
        })
        assertEquals(FastCompaction.Outcome.TRIM_ONLY_SUMMARY_FAILED, result.outcome)
        assertEquals("失败只调一次，不折半、不重试", 1, summarizerCalls)
        assertTrue(result.rollingSummary.isEmpty)
        assertTrue(result.compressedSegments.isEmpty())
        assertEquals("回落结果就是 trimOnly 的裁剪版", history, result.messages)
    }

    @Test
    fun `expired total budget never calls the summarizer`() = runBlocking {
        // 总预算 60s 已耗尽：直接回落 trim-only，一次模型调用都不发。
        val history = untrimmableHistory()
        var summarizerCalls = 0
        val result = compact(
            history,
            summarizer = {
                summarizerCalls++
                "should never be called"
            },
            budget = CompactionBudget.start(nowMs = System.currentTimeMillis() - 61_000L),
        )
        assertEquals(FastCompaction.Outcome.TRIM_ONLY_SUMMARY_FAILED, result.outcome)
        assertEquals("预算耗尽不调模型", 0, summarizerCalls)
        assertEquals("回落结果就是 trimOnly 的裁剪版", history, result.messages)
    }

    @Test
    fun `summary prompt merges the rolling summary as background, not as a goal`() = runBlocking {
        // 旧路"Previous context summary + New conversation to merge"的合并帧
        // 已随旧函数删除；新路的等价物是 buildSummaryPrompt 里的
        // "Previous rolling summary:"——滚动摘要只当背景，不当待办。
        val rolling = IncrementalCompactionStore.RollingSummary(
            text = "Earlier: TOPIC-ALPHA was completed.",
        )
        val prompt = FastCompaction.buildSummaryPrompt(
            segmentText = "user asked about TOPIC-BETA\n[tool file_write]\n",
            rollingSummary = rolling,
        )
        assertTrue(prompt.contains("Previous rolling summary:\nEarlier: TOPIC-ALPHA was completed."))
        assertTrue(prompt.contains("Segment to summarize:\nuser asked about TOPIC-BETA"))
        assertTrue("滚动摘要在段之前出现", prompt.indexOf("Previous rolling summary:") < prompt.indexOf("Segment to summarize:"))
        assertTrue("提示词仍限长", prompt.length < 3_000)

        // 空滚动摘要时不出现这行。
        val emptyPrompt = FastCompaction.buildSummaryPrompt(
            segmentText = "user asked about TOPIC-BETA\n",
            rollingSummary = IncrementalCompactionStore.RollingSummary(),
        )
        assertFalse(emptyPrompt.contains("Previous rolling summary:"))
    }
}
