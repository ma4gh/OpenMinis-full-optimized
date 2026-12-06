package com.openminis.app.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WeakNetworkQueue 的 JVM 单元测试。纯逻辑。
 */
class WeakNetworkQueueTest {

    @Test
    fun `enqueue and drain in order`() {
        WeakNetworkQueue.clear()
        WeakNetworkQueue.setOnline(true)
        assertTrue(WeakNetworkQueue.enqueue("第一条"))
        assertTrue(WeakNetworkQueue.enqueue("第二条"))
        assertEquals(2, WeakNetworkQueue.size)
        val drained = WeakNetworkQueue.takeAll()
        assertEquals(listOf("第一条", "第二条"), drained.map { it.text })
        assertEquals(0, WeakNetworkQueue.size)
        assertTrue(WeakNetworkQueue.takeAll().isEmpty())
    }

    @Test
    fun `queue is bounded at five`() {
        WeakNetworkQueue.clear()
        repeat(5) { assertTrue(WeakNetworkQueue.enqueue("消息 $it")) }
        assertFalse(WeakNetworkQueue.enqueue("第六条进不来"))
        assertEquals(5, WeakNetworkQueue.size)
        WeakNetworkQueue.clear()
    }

    @Test
    fun `blank text is not queued`() {
        WeakNetworkQueue.clear()
        assertFalse(WeakNetworkQueue.enqueue("   "))
        assertEquals(0, WeakNetworkQueue.size)
    }

    @Test
    fun `online flag toggles`() {
        WeakNetworkQueue.setOnline(false)
        assertFalse(WeakNetworkQueue.isOnline)
        WeakNetworkQueue.setOnline(true)
        assertTrue(WeakNetworkQueue.isOnline)
    }
}
