package com.openminis.app.ui.chat

import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.tools.ToolExecutionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-tool-result-cap] 工具结果中央上限 + [T-delegate-result-truncate]
 * 子代理结果截断：纯逻辑，可在 JVM 上直接测。
 */
class ToolResultWrapCapTest {

    private fun result(output: String) = ToolExecutionResult(output, true)

    @Test
    fun `short tool result passes through unchanged`() {
        val part = ToolResultWrap.part("tu1", "shell_execute", "hello", result("hello"))
        assertEquals("hello", (part as AgentContentPart.ToolResult).content)
        assertFalse(part.isError)
    }

    @Test
    fun `tool result over 50k keeps head and tail with a marker`() {
        val head = "H".repeat(30_000)
        val tail = "T".repeat(30_000)
        val content = head + "M".repeat(10_000) + tail
        assertEquals(70_000, content.length)
        val part = ToolResultWrap.part("tu1", "browser_use", content, result(content))
        val out = (part as AgentContentPart.ToolResult).content
        assertTrue("capped at ~50k + marker", out.length <= 50_000 + 200)
        assertTrue(out.startsWith("H".repeat(100)))
        assertTrue(out.endsWith("T".repeat(100)))
        assertTrue(out.contains("omitted"))
        assertFalse(out.contains("M".repeat(100)))
    }

    @Test
    fun `exactly 50k is not truncated`() {
        val content = "x".repeat(50_000)
        val part = ToolResultWrap.part("tu1", "file_read", content, result(content))
        assertEquals(50_000, (part as AgentContentPart.ToolResult).content.length)
    }

    @Test
    fun `delegate result under 2000 chars is untouched`() {
        val content = """{"status":"done","result":"ok"}"""
        assertEquals(content, truncateDelegateResultForParent(content))
    }

    @Test
    fun `delegate result over 2000 chars is truncated with a pointer to the child session`() {
        val content = "y".repeat(5000)
        val out = truncateDelegateResultForParent(content)
        assertTrue(out.startsWith("y".repeat(100)))
        assertTrue(out.contains("已截断"))
        assertTrue(out.contains("原文见子代理会话"))
        assertTrue(out.contains("5000"))
        assertTrue("head kept + short marker", out.length < 2500)
    }
}
