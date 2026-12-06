package com.openminis.app.provider

import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AiConnectionPolicy.RetryTrim 的 JVM 单元测试。纯逻辑，无网络、无 Android 框架。
 *
 * 覆盖：首发/小请求不裁、按重试次数升级的预算与保留轮数、滚动摘要钉住、
 * tool_use/tool_result 不拆散、运行时提醒不占保留轮数、钉住内容超预算时
 * 尽力而为、入参不被修改、默认估算（ContextSizeMeter）真实走通。
 */
class RetryTrimTest {

    private fun user(text: String) = LLMMessage(role = LLMMessage.Role.USER, content = text)
    private fun assistant(text: String) = LLMMessage(role = LLMMessage.Role.ASSISTANT, content = text)

    /** 每条消息固定 1000 token 的确定性估算，让切口位置可精确断言。 */
    private val flat1000: (LLMMessage) -> Int = { 1_000 }

    /** turns 轮 user/assistant，每条 1000 token。 */
    private fun bigHistory(turns: Int): List<LLMMessage> {
        val out = ArrayList<LLMMessage>()
        for (i in 0 until turns) {
            out += user("user turn $i")
            out += assistant("assistant turn $i")
        }
        return out
    }

    @Test
    fun `ladder values escalate with attempt`() {
        assertEquals(0.70, AiConnectionPolicy.RetryTrim.budgetFraction(1), 0.001)
        assertEquals(0.50, AiConnectionPolicy.RetryTrim.budgetFraction(2), 0.001)
        assertEquals(0.35, AiConnectionPolicy.RetryTrim.budgetFraction(3), 0.001)
        assertEquals(0.35, AiConnectionPolicy.RetryTrim.budgetFraction(99), 0.001)
        assertEquals(4, AiConnectionPolicy.RetryTrim.keepRecentUserTurns(1))
        assertEquals(3, AiConnectionPolicy.RetryTrim.keepRecentUserTurns(2))
        assertEquals(2, AiConnectionPolicy.RetryTrim.keepRecentUserTurns(3))
        assertEquals(2, AiConnectionPolicy.RetryTrim.keepRecentUserTurns(99))
    }

    @Test
    fun `attempt 0 sends unchanged`() {
        val history = bigHistory(6) // 12 msgs x 1000 = 12_000 tokens
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 0, flat1000)
        assertFalse(result.trimmed)
        assertEquals(0, result.droppedMessages)
        assertEquals(12, result.messages.size)
        assertEquals(history.map { it.content }, result.messages.map { it.content })
    }

    @Test
    fun `small request is not trimmed even on last retry`() {
        val history = listOf(user("hi"), assistant("hello"), user("bye"))
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 3, flat1000)
        assertFalse(result.trimmed)
        assertEquals(3, result.messages.size)
    }

    @Test
    fun `attempt 1 drops oldest whole messages down to budget`() {
        val history = bigHistory(6) // 12_000 tokens, budget 70% = 8_400
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 1, flat1000)
        assertTrue(result.trimmed)
        assertEquals(4, result.droppedMessages)
        assertEquals(8, result.messages.size)
        assertEquals(8_400, result.budgetTokens)
        assertEquals(12_000, result.estimatedTokensBefore)
        assertEquals(8_000, result.estimatedTokensAfter)
        assertEquals(4, result.keptUserTurns)
        // 切口落在真实用户消息边界：第一条保留的是第 3 轮用户消息。
        assertEquals("user turn 2", result.messages.first().content)
        // 最新一条消息一定保留。
        assertEquals(history.last(), result.messages.last())
    }

    @Test
    fun `attempt 3 trims harder than attempt 1`() {
        val history = bigHistory(6) // 12_000 tokens, budget 35% = 4_200
        val first = AiConnectionPolicy.RetryTrim.trimForRetry(history, 1, flat1000)
        val third = AiConnectionPolicy.RetryTrim.trimForRetry(history, 3, flat1000)
        assertEquals(8, third.droppedMessages)
        assertEquals(4, third.messages.size)
        assertEquals(2, third.keptUserTurns)
        assertTrue(
            "attempt 3 must drop at least as much as attempt 1",
            third.droppedMessages > first.droppedMessages,
        )
        assertEquals("user turn 4", third.messages.first().content)
        assertEquals(history.last(), third.messages.last())
    }

    @Test
    fun `summary message is pinned and bounds the cut`() {
        val history = bigHistory(6).toMutableList()
        // 摘要附在第 2 条用户消息上（compacted() 的做法：摘要内联进锚点后的
        // 首条用户消息）。它钉住了切口：即使预算想删 4 条，也只能删到它之前。
        history[2] = user("<context-summary>\nold summary\n</context-summary>")
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 1, flat1000)
        assertEquals(2, result.droppedMessages)
        assertEquals(history[2], result.messages.first())
        assertTrue(result.messages.any { AiConnectionPolicy.RetryTrim.carriesSummary(it) })
        assertEquals(history.last(), result.messages.last())
    }

    @Test
    fun `tool pairs are never split by the cut`() {
        // 6 轮完整 tool 回合：user 提问 / assistant 调工具 / user 回工具结果 / assistant 回复。
        val history = ArrayList<LLMMessage>()
        for (round in 0 until 6) {
            history += user("q$round")
            history += LLMMessage(
                role = LLMMessage.Role.ASSISTANT,
                content = "",
                contentParts = listOf(AgentContentPart.ToolUse("t$round", "shell_execute", JSONObject())),
            )
            history += LLMMessage(
                role = LLMMessage.Role.USER,
                content = "",
                contentParts = listOf(AgentContentPart.ToolResult("t$round", "shell_execute", "ok")),
            )
            history += assistant("a$round")
        }
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 1, flat1000)
        assertTrue(result.trimmed)
        assertEquals(8, result.droppedMessages)
        assertEquals("q2", result.messages.first().content)
        val keptUses = result.messages.flatMap { it.contentParts }
            .filterIsInstance<AgentContentPart.ToolUse>().map { it.id }.toSet()
        val keptResults = result.messages.flatMap { it.contentParts }
            .filterIsInstance<AgentContentPart.ToolResult>().map { it.id }.toSet()
        assertEquals(
            "every kept tool_result must keep its tool_use",
            keptResults, keptUses,
        )
    }

    @Test
    fun `runtime reminders do not consume a kept turn`() {
        val history = listOf(
            user("q0"), assistant("a0"),
            user("q1"), assistant("a1"),
            user("q2"), assistant("a2"),
            user("q3"), assistant("a3"),
            // app 插入的运行时提醒：USER 角色，但不是真实用户轮。
            user("[escaped: system-reminder>[Minis runtime reminder] remember SOUL.md[escaped: /system-reminder>"),
            assistant("a4"),
            user("q4"),
        )
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 3, flat1000)
        // 若提醒被算成一轮，钉住轮会是提醒 + q4，切口落在提醒处；
        // 正确结果：切口落在 q3，提醒只是顺带保留在尾部。
        assertEquals("q3", result.messages.first().content)
        assertEquals(2, result.keptUserTurns)
    }

    @Test
    fun `pinned content survives even when it alone exceeds the budget`() {
        val history = bigHistory(6).toMutableList()
        history[history.lastIndex] = user("LAST: huge final request")
        val estimator: (LLMMessage) -> Int = { msg ->
            if (msg.content.startsWith("LAST")) 50_000 else 1_000
        }
        // 总计 61_000，attempt 3 预算 21_350，但最后两条钉住消息（第 6 轮用户
        // 消息 + 最新一条 50_000）本身就 51_000，远超预算。切口只能退到
        // 最早钉住消息（下标 10）之前：删 10 条，留 2 条。
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 3, estimator)
        assertTrue(result.trimmed)
        assertEquals(10, result.droppedMessages)
        assertEquals(10_000, result.droppedTokens)
        assertEquals(51_000, result.estimatedTokensAfter)
        assertEquals("LAST: huge final request", result.messages.last().content)
        assertTrue(
            "best effort: pinned content may exceed the budget, but nothing pinned is dropped",
            result.estimatedTokensAfter > result.budgetTokens,
        )
    }

    @Test
    fun `input list is never mutated`() {
        val history = bigHistory(6)
        val snapshot = history.map { it.content }
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 1, flat1000)
        assertEquals(snapshot, history.map { it.content })
        assertEquals(12, history.size)
        assertNotSame(history, result.messages)
    }

    @Test
    fun `default estimator trims a realistic large history`() {
        // 真实 ContextSizeMeter：每条 4000 个字母约 897 token，12 条约 10_764。
        val history = ArrayList<LLMMessage>()
        for (i in 0 until 6) {
            history += user("x".repeat(4000))
            history += assistant("y".repeat(4000))
        }
        val result = AiConnectionPolicy.RetryTrim.trimForRetry(history, 1)
        assertTrue(result.trimmed)
        assertTrue(result.estimatedTokensAfter < result.estimatedTokensBefore)
        assertEquals(history.last(), result.messages.last())
    }
}
