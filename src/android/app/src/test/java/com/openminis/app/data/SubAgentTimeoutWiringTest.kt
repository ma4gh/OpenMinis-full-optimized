package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 任务 5a：SubAgentTimeout 接线测试。
 * 纯逻辑部分直接测 collect()/partialSummary()；循环里的两个调用点
 * （wait 模式与 background 模式的 resultJson）以源码事实钉住，
 * 因为 ChatViewModel 需要 Android 运行时才能执行。
 */
class SubAgentTimeoutWiringTest {

    @Test
    fun `running child past its deadline collects as timed out with partial output`() {
        val startedAt = 1_000_000L
        val deadline = startedAt + 10 * 60_000L // minutes 预算（默认 10 分钟）
        val longOutput = "x".repeat(600)
        val collected = SubAgentTimeout.collect(
            listOf(
                SubAgentTimeout.SubAgentResult(
                    id = "child-1",
                    status = SubAgentTimeout.Status.RUNNING,
                    output = longOutput,
                    elapsedMs = 10 * 60_000L,
                ),
            ),
            deadlineMs = deadline,
            nowMs = deadline + 1,
        )
        assertEquals(1, collected.timedOut.size)
        assertEquals(SubAgentTimeout.Status.TIMED_OUT, collected.timedOut[0].status)
        assertTrue(collected.ready.isEmpty())
        assertTrue(collected.stillRunning.isEmpty())
        // partialSummary：500 字截断 + 超时标注，让父模型知道缺失不是“不存在”。
        val summary = SubAgentTimeout.partialSummary(collected.timedOut)
        assertTrue(summary.contains("timed_out"))
        assertTrue(summary.contains("do not treat missing parts as absent"))
        assertTrue(summary.contains("…(truncated)"))
        assertTrue(summary.length < longOutput.length)
    }

    @Test
    fun `running child before its deadline is still running, not timed out`() {
        val collected = SubAgentTimeout.collect(
            listOf(
                SubAgentTimeout.SubAgentResult(
                    id = "child-1",
                    status = SubAgentTimeout.Status.RUNNING,
                    output = "working",
                    elapsedMs = 60_000L,
                ),
            ),
            deadlineMs = 600_000L,
            nowMs = 120_000L,
        )
        assertTrue(collected.timedOut.isEmpty())
        assertEquals(1, collected.stillRunning.size)
    }

    @Test
    fun `both delegate result paths use the timeout summary`() {
        val src = File("src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt").readText()
        // helper 本身存在，且两个 resultJson 调用点都传了它。
        assertTrue(src.contains("private fun subAgentTimeoutSummary("))
        assertTrue(src.contains("SubAgentTimeout.collect("))
        assertTrue(src.contains("SubAgentTimeout.partialSummary("))
        assertTrue(src.contains("modelFacingResult"))
        // 超时才换汇总：正常完成仍给原始 lastText / result。
        assertTrue(src.contains("if (finalStatus == \"timeout\")"))
        assertTrue(src.contains("finished.state == com.openminis.app.agent.jobs.AgentJobState.TIMEOUT"))
        // deadline 是分钟预算，不是写死的 120 秒。
        assertTrue(src.contains("args.minutes * 60_000L"))
    }
}
