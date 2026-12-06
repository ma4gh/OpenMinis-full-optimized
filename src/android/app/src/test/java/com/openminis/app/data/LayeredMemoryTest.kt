package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LayeredMemory 的 JVM 单元测试。纯逻辑，无 Android 框架。
 * estimateTokens 用“字符数 / 4”近似，只用于测试预算逻辑，
 * 正式代码里调用方传 ContextSizeMeter::estimateTokens。
 */
class LayeredMemoryTest {

    private val approxTokens: (String) -> Int = { it.length / 4 + 1 }

    @Test
    fun `todo outranks preference under a tight budget`() {
        val items = listOf(
            LayeredMemory.MemoryItem("p1", LayeredMemory.Kind.PREFERENCE, "likes dark mode, ".repeat(20)),
            LayeredMemory.MemoryItem("t1", LayeredMemory.Kind.TODO, "buy milk"),
        )
        // 预算只够一条：TODO 分数高，应该被选中，偏好被丢掉。
        val out = LayeredMemory.select(items, query = "milk", budgetTokens = 10, estimateTokens = approxTokens)
        assertEquals(listOf("t1"), out.map { it.id })
    }

    @Test
    fun `keyword overlap boosts matching memory`() {
        val items = listOf(
            LayeredMemory.MemoryItem("a", LayeredMemory.Kind.FACT, "the server is in Frankfurt"),
            LayeredMemory.MemoryItem("b", LayeredMemory.Kind.FACT, "the cat is black"),
        )
        val out = LayeredMemory.select(items, query = "Frankfurt server", budgetTokens = 1_000, estimateTokens = approxTokens)
        assertEquals("a", out.first().id)
    }

    @Test
    fun `empty query still returns items within budget`() {
        val items = listOf(
            LayeredMemory.MemoryItem("a", LayeredMemory.Kind.FACT, "hello world"),
        )
        val out = LayeredMemory.select(items, query = "", budgetTokens = 1_000, estimateTokens = approxTokens)
        assertTrue(out.size == 1)
    }

    @Test
    fun `zero budget returns nothing`() {
        val items = listOf(
            LayeredMemory.MemoryItem("a", LayeredMemory.Kind.FACT, "hello world"),
        )
        assertTrue(LayeredMemory.select(items, query = "hello", budgetTokens = 0, estimateTokens = approxTokens).isEmpty())
    }
}
