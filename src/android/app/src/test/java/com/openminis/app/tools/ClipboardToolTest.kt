package com.openminis.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ClipboardTool 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 005 README。
 */
class ClipboardToolTest {

    private class FakeStore(var text: String? = null) : ClipboardTool.ClipboardStore {
        var written: String? = null
        override fun readText(): String? = text
        override fun writeText(text: String): Boolean {
            written = text
            return true
        }
    }

    @Test
    fun `read in foreground returns text`() {
        val store = FakeStore("hello")
        val result = ClipboardTool.read(store, isForeground = true)
        assertTrue(result is ClipboardTool.ReadResult.Ok)
        assertEquals("hello", (result as ClipboardTool.ReadResult.Ok).text)
    }

    @Test
    fun `read in background is denied`() {
        val store = FakeStore("hello")
        assertTrue(
            ClipboardTool.read(store, isForeground = false) is
                ClipboardTool.ReadResult.DeniedNotForeground,
        )
    }

    @Test
    fun `read empty clipboard returns Empty`() {
        val store = FakeStore(null)
        assertTrue(
            ClipboardTool.read(store, isForeground = true) is ClipboardTool.ReadResult.Empty,
        )
    }

    @Test
    fun `read truncates overlong text to 8192 chars`() {
        val store = FakeStore("a".repeat(9000))
        val result = ClipboardTool.read(store, isForeground = true) as ClipboardTool.ReadResult.Ok
        assertEquals(8192, result.text.length)
    }

    @Test
    fun `write without consent is denied and store untouched`() {
        val store = FakeStore()
        assertTrue(
            ClipboardTool.write(store, "x", userConfirmed = false) is
                ClipboardTool.WriteResult.DeniedNoConsent,
        )
        assertEquals(null, store.written)
    }

    @Test
    fun `write with consent truncates to 8192 chars`() {
        val store = FakeStore()
        val result = ClipboardTool.write(store, "b".repeat(9000), userConfirmed = true)
        assertTrue(result is ClipboardTool.WriteResult.Ok)
        assertEquals(8192, store.written?.length)
    }

    @Test
    fun `truncate keeps short text unchanged`() {
        assertEquals("abc", ClipboardTool.truncate("abc"))
    }
}
