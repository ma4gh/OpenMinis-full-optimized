package com.openminis.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SystemSettingsTool 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 005 README。
 */
class SystemSettingsToolTest {

    private class FakeGate(var granted: Boolean) : SystemSettingsTool.SettingsPermissionGate {
        override fun isWriteSettingsGranted(): Boolean = granted
    }

    private class FakeWriter : SystemSettingsTool.SystemSettingsWriter {
        var brightness: Int? = null
        var volume: Int? = null
        var dnd: Boolean? = null
        override fun writeBrightness(value: Int): Boolean {
            brightness = value
            return true
        }

        override fun writeVolume(value: Int): Boolean {
            volume = value
            return true
        }

        override fun setDnd(enabled: Boolean): Boolean {
            dnd = enabled
            return true
        }
    }

    @Test
    fun `whitelist contains only brightness volume dnd`() {
        assertEquals(setOf("brightness", "volume", "dnd"), SystemSettingsTool.WRITABLE_KEYS)
        assertFalse(SystemSettingsTool.isWritableKey("wifi"))
        assertFalse(SystemSettingsTool.isWritableKey("airplane_mode"))
    }

    @Test
    fun `write without permission is denied and writer untouched`() {
        val writer = FakeWriter()
        val outcome = SystemSettingsTool.applyWrite(
            FakeGate(false), writer, "brightness", intValue = 100,
        )
        assertTrue(outcome is SystemSettingsTool.WriteOutcome.DeniedNoPermission)
        assertEquals(null, writer.brightness)
    }

    @Test
    fun `write non-whitelisted key is denied`() {
        val writer = FakeWriter()
        val outcome = SystemSettingsTool.applyWrite(
            FakeGate(true), writer, "wifi", boolValue = true,
        )
        assertTrue(outcome is SystemSettingsTool.WriteOutcome.DeniedNotWhitelisted)
        assertEquals("wifi", (outcome as SystemSettingsTool.WriteOutcome.DeniedNotWhitelisted).key)
    }

    @Test
    fun `brightness out of range is denied not clamped`() {
        val writer = FakeWriter()
        val outcome = SystemSettingsTool.applyWrite(
            FakeGate(true), writer, "brightness", intValue = 300,
        )
        assertTrue(outcome is SystemSettingsTool.WriteOutcome.DeniedOutOfRange)
        assertEquals(null, writer.brightness)
    }

    @Test
    fun `volume out of range is denied`() {
        val writer = FakeWriter()
        assertTrue(
            SystemSettingsTool.applyWrite(FakeGate(true), writer, "volume", intValue = -1)
                is SystemSettingsTool.WriteOutcome.DeniedOutOfRange,
        )
    }

    @Test
    fun `valid brightness write succeeds`() {
        val writer = FakeWriter()
        val outcome = SystemSettingsTool.applyWrite(
            FakeGate(true), writer, "brightness", intValue = 128,
        )
        assertTrue(outcome is SystemSettingsTool.WriteOutcome.Ok)
        assertEquals(128, writer.brightness)
    }

    @Test
    fun `dnd write succeeds with permission`() {
        val writer = FakeWriter()
        val outcome = SystemSettingsTool.applyWrite(
            FakeGate(true), writer, "dnd", boolValue = true,
        )
        assertTrue(outcome is SystemSettingsTool.WriteOutcome.Ok)
        assertEquals(true, writer.dnd)
    }
}
