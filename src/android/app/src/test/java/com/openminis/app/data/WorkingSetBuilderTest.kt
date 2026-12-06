package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WorkingSetBuilder 的 JVM 单元测试。纯逻辑，无 Android 框架。
 * 估算函数用“每条消息 10 token”代替真实 tokenizer。
 */
class WorkingSetBuilderTest {

    private fun msg(role: String, text: String, toolCallId: String? = null, toolResultFor: String? = null) =
        WorkingSetBuilder.Message(role = role, text = text, toolCallId = toolCallId, toolResultFor = toolResultFor)

    private val tenTokens: (WorkingSetBuilder.Message) -> Int = { 10 }

    @Test
    fun `recent window keeps last N and folds middle into placeholder`() {
        val history = (1..20).map { msg("user", "消息$it") }
        val ws = WorkingSetBuilder.build(
            rollingSummary = "旧对话摘要",
            allMessages = history,
            recentKeep = 10,
            budgetTokens = 1000,
            estimateTokens = tenTokens,
        )
        assertEquals("旧对话摘要", ws.summary)
        assertTrue(ws.hasOmittedPlaceholder)
        assertEquals(10, ws.droppedCount)
        // 占位消息 + 最近 10 条。
        assertEquals(11, ws.messages.size)
        assertEquals("system", ws.messages.first().role)
        assertTrue(ws.messages.first().text.contains("10"))
        assertEquals("消息20", ws.messages.last().text)
        assertFalse(ws.overBudget)
    }

    @Test
    fun `orphan tool result is dropped`() {
        val history = listOf(
            msg("user", "查天气"),
            msg("tool", "晴 25 度", toolResultFor = "call_不存在的调用"),
            msg("user", "好的"),
        )
        val ws = WorkingSetBuilder.build(
            rollingSummary = null,
            allMessages = history,
            recentKeep = 10,
            budgetTokens = 1000,
            estimateTokens = tenTokens,
        )
        assertEquals(1, ws.droppedCount)
        assertTrue(ws.messages.none { it.toolResultFor == "call_不存在的调用" })
        assertEquals(2, ws.messages.size)
    }

    @Test
    fun `tool result in window expands back to its tool use`() {
        val history = listOf(
            msg("user", "第1轮"),
            msg("assistant", "我来查", toolCallId = "call_1"),
            msg("tool", "结果", toolResultFor = "call_1"),
            msg("user", "第2轮"),
            msg("user", "第3轮"),
        )
        // recentKeep = 3 时窗口本是 [tool_result, 第2轮, 第3轮]，
        // 必须向前扩到配对的 tool_use。
        val ws = WorkingSetBuilder.build(
            rollingSummary = null,
            allMessages = history,
            recentKeep = 3,
            budgetTokens = 1000,
            estimateTokens = tenTokens,
        )
        val roles = ws.messages.map { it.text }
        assertTrue(roles.contains("我来查"))
        assertTrue(roles.contains("结果"))
        // 成对：tool_use 在 tool_result 之前。
        assertTrue(roles.indexOf("我来查") < roles.indexOf("结果"))
    }

    @Test
    fun `over budget drops oldest recent first but never summary or last message`() {
        val history = (1..10).map { msg("user", "消息$it") }
        // 预算只够 3 条消息：占位不计（无中间段），从最旧的最近轮开始丢。
        val ws = WorkingSetBuilder.build(
            rollingSummary = "摘要不能丢",
            allMessages = history,
            recentKeep = 10,
            budgetTokens = 30,
            estimateTokens = tenTokens,
        )
        assertEquals("摘要不能丢", ws.summary)
        assertEquals("消息10", ws.messages.last().text)
        assertEquals(3, ws.messages.size)
        assertFalse(ws.overBudget)
        assertEquals(7, ws.droppedCount)
    }

    @Test
    fun `still over budget with only last message reports overBudget`() {
        val history = listOf(msg("user", "很长很长的当前请求"))
        val ws = WorkingSetBuilder.build(
            rollingSummary = "摘要",
            allMessages = history,
            recentKeep = 10,
            budgetTokens = 5,
            estimateTokens = { 100 },
        )
        assertTrue(ws.overBudget)
        assertEquals(1, ws.messages.size)
        assertEquals("很长很长的当前请求", ws.messages.first().text)
    }
}
