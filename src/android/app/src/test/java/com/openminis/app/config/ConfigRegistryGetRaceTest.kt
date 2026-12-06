package com.openminis.app.config

import com.openminis.app.ProductionSources
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * ConfigRegistry.get() 竞态：P0-4 异步启动后 init 在 phase-2 的 IO 协程里跑，
 * UI 在 CORE_READY 就放行，调用方可能在 init 前几十毫秒到达 get()。
 * get() 现在等初始化完成（默认 5s 超时），而不是直接 throw。
 *
 * 纯 JVM 测试：get()/installForTest()/resetForTest() 只用
 * java.util.concurrent，不碰 Context/DB，所以不用 Robolectric。
 * init() 本身（Context + Repository）不在这里测。
 */
class ConfigRegistryGetRaceTest {

    private val registry = ConfigRegistry()

    @Before
    fun setUp() = ConfigRegistry.resetForTest()

    @After
    fun tearDown() = ConfigRegistry.resetForTest()

    @Test
    fun `get before init waits and returns the registry installed mid-wait`() {
        val installer = thread {
            Thread.sleep(200)
            ConfigRegistry.installForTest(registry)
        }
        val start = System.nanoTime()
        val got = ConfigRegistry.get()
        val waitedMs = (System.nanoTime() - start) / 1_000_000
        installer.join(5_000)
        assertSame("the waiter gets the installed registry", registry, got)
        assertTrue("get() actually waited for init (waited ${waitedMs}ms)", waitedMs >= 150)
        assertTrue("get() did not wait anywhere near the full timeout (waited ${waitedMs}ms)", waitedMs < 4_000)
    }

    @Test
    fun `get times out with an explicit error when init never runs`() {
        val start = System.nanoTime()
        try {
            ConfigRegistry.get(timeoutMs = 200)
            fail("expected get() to throw once the timeout runs out")
        } catch (e: IllegalStateException) {
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            assertTrue("message: ${e.message}", e.message.orEmpty().contains("not initialized"))
            assertTrue("message: ${e.message}", e.message.orEmpty().contains("200ms"))
            assertTrue("message names the safe-mode case: ${e.message}", e.message.orEmpty().contains("safe-mode"))
            assertTrue("get() waited out (most of) the timeout (elapsed ${elapsedMs}ms)", elapsedMs >= 150)
            assertTrue("get() did not hang past the timeout (elapsed ${elapsedMs}ms)", elapsedMs < 3_000)
        }
    }

    @Test
    fun `get after init returns immediately`() {
        ConfigRegistry.installForTest(registry)
        val start = System.nanoTime()
        assertSame(registry, ConfigRegistry.get())
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertTrue("already-initialized get() must not wait (elapsed ${elapsedMs}ms)", elapsedMs < 2_000)
    }

    @Test
    fun `tryGet never blocks and is null before init, the instance after`() {
        assertNull("nothing installed yet", ConfigRegistry.tryGet())
        ConfigRegistry.installForTest(registry)
        assertSame(registry, ConfigRegistry.tryGet())
    }

    @Test
    fun `installForTest is first-wins like init`() {
        val first = ConfigRegistry.installForTest(registry)
        val second = ConfigRegistry.installForTest(ConfigRegistry())
        assertSame(registry, first)
        assertSame("the second install must not replace the first", registry, second)
        assertSame(registry, ConfigRegistry.get())
    }

    @Test
    fun `a failed init attempt fails fast with its cause instead of waiting out the timeout`() {
        ConfigRegistry.recordFailureForTest(IllegalStateException("boom"))
        val start = System.nanoTime()
        try {
            ConfigRegistry.get(timeoutMs = 5_000)
            fail("expected get() to throw the recorded init failure")
        } catch (e: IllegalStateException) {
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            assertTrue("message: ${e.message}", e.message.orEmpty().contains("init failed"))
            assertEquals("the init failure is the cause", "boom", e.cause?.message)
            assertTrue("failed init must not wait out the timeout (elapsed ${elapsedMs}ms)", elapsedMs < 2_000)
        }
    }

    @Test
    fun `get waits on the init latch with a 5s default, it does not throw bare`() {
        val src = ProductionSources.read("config/ConfigRegistry.kt")
        assertTrue(src.contains("latch.await("))
        assertTrue(src.contains("GET_TIMEOUT_MS = 5_000"))
        assertTrue(src.contains("fun get(timeoutMs: Long"))
        assertFalse(
            "the old bare throw is gone",
            src.contains("INSTANCE ?: error(\"ConfigRegistry not initialized; call init()"),
        )
    }
}
