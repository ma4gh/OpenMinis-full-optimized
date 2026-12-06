package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TokenVisibility 的 JVM 单元测试。纯逻辑，无 Android 框架。
 */
class TokenVisibilityTest {

    @Test
    fun `total sums all five parts`() {
        val usage = TokenVisibility(
            promptTokens = 100,
            historyTokens = 2000,
            toolTokens = 300,
            memoryTokens = 150,
            outputReserved = 500,
        )
        assertEquals(3050, usage.total())
    }

    @Test
    fun `overBudget is strict greater than limit`() {
        val usage = TokenVisibility(promptTokens = 100, historyTokens = 900)
        assertFalse(usage.overBudget(1000)) // 等于上限不算超。
        assertTrue(usage.overBudget(999))
    }

    @Test
    fun `remaining can go negative`() {
        val usage = TokenVisibility(promptTokens = 1200)
        assertEquals(-200, usage.remaining(1000))
    }

    @Test
    fun `status line is one line of Chinese with total`() {
        val usage = TokenVisibility(
            promptTokens = 100,
            historyTokens = 2000,
            toolTokens = 300,
            memoryTokens = 150,
            outputReserved = 500,
        )
        val line = usage.renderStatusLine()
        assertFalse(line.contains("\n"))
        assertTrue(line.contains("提示词 100"))
        assertTrue(line.contains("历史 2000"))
        assertTrue(line.contains("工具 300"))
        assertTrue(line.contains("记忆 150"))
        assertTrue(line.contains("预留输出 500"))
        assertTrue(line.contains("合计 3050"))
    }

    @Test
    fun `defaults are zero`() {
        assertEquals(0, TokenVisibility().total())
        assertFalse(TokenVisibility().overBudget(100))
    }
}
