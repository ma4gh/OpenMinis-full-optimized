package com.openminis.app.ui.chat

import com.openminis.app.tools.ToolExecutionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-tool-timeout] 工具类别超时：已有自身超时的类别不重复包，
 * 其余类别 120 秒，超时答案带 timedOut=true。
 */
class ToolTimeoutTest {

    @Test
    fun `tools with their own timeout are not wrapped`() {
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("shell_execute"))
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("browser_use"))
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("file_read"))
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("file_write"))
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("file_edit"))
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("subagent_task"))
        assertNull(ForegroundToolInterrupts.toolTimeoutMs("delegate_task"))
    }

    @Test
    fun `everything else gets 120s`() {
        assertEquals(120_000L, ForegroundToolInterrupts.toolTimeoutMs("web_fetch"))
        assertEquals(120_000L, ForegroundToolInterrupts.toolTimeoutMs("app_list"))
        assertEquals(120_000L, ForegroundToolInterrupts.toolTimeoutMs("query_media"))
        assertEquals(120_000L, ForegroundToolInterrupts.toolTimeoutMs("some_plugin_tool"))
        assertEquals(ForegroundToolInterrupts.DEFAULT_TOOL_TIMEOUT_MS, ForegroundToolInterrupts.toolTimeoutMs("web_fetch"))
    }

    @Test
    fun `timeout result is a failed timedOut result`() {
        val r: ToolExecutionResult = ForegroundToolInterrupts.toolTimeoutResult("web_fetch", 120_000L)
        assertFalse(r.success)
        assertTrue(r.timedOut)
        assertTrue(r.output.contains("web_fetch"))
        assertTrue(r.output.contains("120"))
    }
}
