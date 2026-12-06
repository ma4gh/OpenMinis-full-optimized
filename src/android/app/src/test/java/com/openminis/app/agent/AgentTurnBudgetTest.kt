package com.openminis.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 整轮预算（任务 3）的 JVM 单元测试。纯逻辑，无 Android 框架
 * （load(Context) 本身不在此测，只测 fromValues / check / 文案；
 * 接线用下面的源码事实测试钉住）。
 */
class AgentTurnBudgetTest {

    @Test
    fun `defaults are 100 turns 30 minutes 200k tokens, not 500`() {
        assertEquals(100, AgentTurnBudget.DEFAULT_MAX_TURNS)
        assertEquals(30, AgentTurnBudget.DEFAULT_MAX_DURATION_MINUTES)
        assertEquals(200_000, AgentTurnBudget.DEFAULT_MAX_TOKENS)
        assertEquals(100, AgentTurnBudget.DEFAULT.maxTurns)
        assertEquals(30 * 60_000L, AgentTurnBudget.DEFAULT.maxDurationMs)
        assertEquals(200_000L, AgentTurnBudget.DEFAULT.maxTokens)
        // 旧的 500 不再是任何一处的默认值：共享 ceiling 也跟到了 100。
        assertEquals(100, AgentLoopLimits.MAX_AGENT_TURNS)
    }

    @Test
    fun `check fires on whichever limit is hit first`() {
        val b = AgentTurnBudget.DEFAULT
        assertNull(AgentTurnBudget.check(b, turnsUsed = 99, elapsedMs = 1L, tokensUsed = 1L))
        assertEquals(
            AgentTurnBudget.LimitHit.TURNS,
            AgentTurnBudget.check(b, turnsUsed = 100, elapsedMs = 1L, tokensUsed = 1L),
        )
        assertEquals(
            AgentTurnBudget.LimitHit.TIME,
            AgentTurnBudget.check(b, turnsUsed = 1, elapsedMs = 30 * 60_000L, tokensUsed = 1L),
        )
        assertEquals(
            AgentTurnBudget.LimitHit.TOKENS,
            AgentTurnBudget.check(b, turnsUsed = 1, elapsedMs = 1L, tokensUsed = 200_000L),
        )
        // 三者同时到顶时轮次优先（顺序稳定即可，取哪一个都有日志可查）。
        assertEquals(
            AgentTurnBudget.LimitHit.TURNS,
            AgentTurnBudget.check(b, turnsUsed = 100, elapsedMs = 30 * 60_000L, tokensUsed = 200_000L),
        )
    }

    @Test
    fun `fromValues clamps out-of-range input and fills defaults`() {
        val clamped = AgentTurnBudget.fromValues(turns = 0, durationMinutes = 9999, tokens = 1)
        assertEquals(1, clamped.maxTurns)
        assertEquals(240 * 60_000L, clamped.maxDurationMs)
        assertEquals(10_000L, clamped.maxTokens)
        val capped = AgentTurnBudget.fromValues(turns = 9999, durationMinutes = 0, tokens = 9_999_999)
        assertEquals(500, capped.maxTurns)
        assertEquals(1 * 60_000L, capped.maxDurationMs)
        assertEquals(1_000_000L, capped.maxTokens)
        assertEquals(AgentTurnBudget.DEFAULT, AgentTurnBudget.fromValues(null, null, null))
    }

    @Test
    fun `budget-hit message is Chinese and names the limit`() {
        val b = AgentTurnBudget.DEFAULT
        val turns = AgentTurnBudget.userMessage(AgentTurnBudget.LimitHit.TURNS, b, 100, 0L, 0L)
        assertTrue(turns.contains("100") && turns.contains("轮"))
        assertTrue(turns.contains("继续"))
        val time = AgentTurnBudget.userMessage(AgentTurnBudget.LimitHit.TIME, b, 0, 30 * 60_000L, 0L)
        assertTrue(time.contains("30") && time.contains("分钟"))
        val tokens = AgentTurnBudget.userMessage(AgentTurnBudget.LimitHit.TOKENS, b, 0, 0L, 200_000L)
        assertTrue(tokens.contains("200000") && tokens.contains("token"))
        val log = AgentTurnBudget.logLine(AgentTurnBudget.LimitHit.TOKENS, b, 5, 60_000L, 200_000L)
        assertTrue(log.contains("hit=TOKENS") && log.contains("turns=5/100"))
    }

    /**
     * 接线钉住：循环读预算、轮首检查、收尾传预算原因、配置项注册。
     * ChatViewModel 需要 Android 运行时才能执行，故以源码事实钉住。
     */
    @Test
    fun `loop reads the budget checks it per turn and finalizes with the hit reason`() {
        val src = File("src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt").readText()
        assertTrue(src.contains("AgentTurnBudget.load(context)"))
        assertTrue(src.contains("AgentTurnBudget.check("))
        assertTrue(src.contains("finalizeAtTurnLimit("))
        assertTrue(src.contains("budgetHit = hit"))
        assertTrue(src.contains("spentTokens += lastUsage"))
        assertTrue("no 500-turn default may remain in the loop", !src.contains("MAX_AGENT_TURNS = "))
        val builtins = File("src/main/java/com/openminis/app/config/ConfigBuiltins.kt").readText()
        assertTrue(builtins.contains("\"agentLoop.maxTurns\""))
        assertTrue(builtins.contains("\"agentLoop.maxDurationMinutes\""))
        assertTrue(builtins.contains("\"agentLoop.maxTokens\""))
        assertTrue(builtins.contains("AgentTurnBudget.PREFS_NAME"))
    }
}
