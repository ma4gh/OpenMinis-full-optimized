package com.openminis.app.ui.chat

import com.openminis.app.data.db.CompactMarkerEntity
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 任务 5b：WorkingSet 兜底（RequestContextBuilder.applyWorkingSetGuard）
 * 的 JVM 单元测试。估算用 ContextSizeMeter：900 个字母 ≈ 200 token。
 */
class WorkingSetGuardTest {

    private fun msg(text: String, user: Boolean = true) = LLMMessage(
        role = if (user) LLMMessage.Role.USER else LLMMessage.Role.ASSISTANT,
        content = text,
    )

    private fun input(window: Int?, compaction: RequestContextBuilder.Compaction? = null) =
        RequestContextBuilder.Input(
            history = emptyList(),
            compaction = compaction,
            contextWindowTokens = { window },
        )

    @Test
    fun `under window passes through untouched`() {
        val history = List(4) { msg("hello $it") }
        val out = RequestContextBuilder.applyWorkingSetGuard(history, input(128_000))
        assertEquals(history, out)
    }

    @Test
    fun `over window keeps only the most recent messages within budget`() {
        // 30 条 × 900 字母（≈200 token，两位数下标的 201 token）≈ 6020 token，窗口 1000。
        // 最近 10 条（2010 token）仍超预算，再从最旧处删到 1000 以内 → 留最后 4 条（804 token）。
        val history = List(30) { i -> msg("m$i " + "a".repeat(895), user = i % 2 == 0) }
        val out = RequestContextBuilder.applyWorkingSetGuard(history, input(1000))
        assertEquals(4, out.size)
        assertEquals(history.last(), out.last())
        assertEquals(history[26], out.first())
    }

    @Test
    fun `last message is always kept even when a single message exceeds the window`() {
        val history = listOf(msg("short"), msg("z".repeat(9000)))
        val out = RequestContextBuilder.applyWorkingSetGuard(history, input(1000))
        assertEquals(listOf(history.last()), out)
    }

    @Test
    fun `tool use and result pairs are not split`() {
        val use = LLMMessage(
            role = LLMMessage.Role.ASSISTANT, content = "",
            contentParts = listOf(AgentContentPart.ToolUse("t1", "shell_execute", JSONObject())),
        )
        val result = LLMMessage(
            role = LLMMessage.Role.USER, content = "",
            contentParts = listOf(AgentContentPart.ToolResult("t1", "shell_execute", "ok")),
        )
        // 28 条旧消息 + 一对 tool 调用/结果（最近），窗口 1000：旧消息全删，pair 都留。
        val history = List(28) { msg("old$it " + "a".repeat(895)) } + listOf(use, result)
        val out = RequestContextBuilder.applyWorkingSetGuard(history, input(1000))
        assertTrue(out.contains(use))
        assertTrue(out.contains(result))
        assertEquals(result, out.last())
    }

    @Test
    fun `compaction in play skips the guard entirely`() {
        val history = List(30) { i -> msg("m$i " + "a".repeat(895)) }
        val marker = CompactMarkerEntity(
            id = "m", sessionId = "", summary = "summary",
            firstKeptSortOrder = 0, compactedCount = 0, createdAt = 0,
            lastCompactedMessageId = "x", version = 2,
        )
        val compaction = RequestContextBuilder.Compaction(summary = "summary", marker = marker)
        val out = RequestContextBuilder.applyWorkingSetGuard(history, input(1000, compaction))
        assertEquals(history, out)
    }

    @Test
    fun `unknown window disables the guard`() {
        val history = List(30) { i -> msg("m$i " + "a".repeat(895)) }
        val out = RequestContextBuilder.applyWorkingSetGuard(history, input(null))
        assertEquals(history, out)
    }

    @Test
    fun `outbound routes through the guard`() {
        val src = File("src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt").readText()
        assertTrue(src.contains("applyWorkingSetGuard("))
        assertTrue(src.contains("fun outbound("))
    }
}
