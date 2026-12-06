package com.openminis.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NotificationTool 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 005 README。
 */
class NotificationToolTest {

    private val now = 10_000L
    private val items = listOf(
        NotificationTool.NotificationItem("com.example.mail", "新邮件", "会议改到三点", 9_000L),
        NotificationTool.NotificationItem("com.example.chat", "小明", "晚上吃饭吗", 9_500L),
        NotificationTool.NotificationItem("com.example.mail", "验证码", "您的验证码是 123456", 5_000L),
        NotificationTool.NotificationItem("com.example.chat", "群聊", "明天交报告", 10_500L),
    )

    @Test
    fun `no filter returns all within now sorted newest first`() {
        val out = NotificationTool.filterNotifications(items, nowMs = now)
        assertEquals(listOf(9_500L, 9_000L, 5_000L), out.map { it.postedMs })
    }

    @Test
    fun `future notification is excluded`() {
        val out = NotificationTool.filterNotifications(items, nowMs = now)
        assertTrue(out.none { it.postedMs == 10_500L })
    }

    @Test
    fun `package filter keeps only that package`() {
        val out = NotificationTool.filterNotifications(items, packageFilter = "com.example.mail", nowMs = now)
        assertEquals(2, out.size)
        assertTrue(out.all { it.packageName == "com.example.mail" })
    }

    @Test
    fun `keyword matches title or text case-insensitively`() {
        val out = NotificationTool.filterNotifications(items, keyword = "验证码", nowMs = now)
        assertEquals(listOf("验证码"), out.map { it.title })
        val out2 = NotificationTool.filterNotifications(items, keyword = "吃饭", nowMs = now)
        assertEquals(listOf("小明"), out2.map { it.title })
    }

    @Test
    fun `maxAgeMs filters old notifications`() {
        val out = NotificationTool.filterNotifications(items, maxAgeMs = 2_000L, nowMs = now)
        assertEquals(listOf(9_500L, 9_000L), out.map { it.postedMs })
    }

    @Test
    fun `checkAccess returns NotEnabled with settings action when disabled`() {
        val gate = NotificationTool.NotificationAccessGate { false }
        val result = NotificationTool.checkAccess(gate)
        assertTrue(result is NotificationTool.GateResult.NotEnabled)
        assertEquals(
            "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS",
            (result as NotificationTool.GateResult.NotEnabled).settingsAction,
        )
    }

    @Test
    fun `checkAccess returns Enabled when enabled`() {
        val gate = NotificationTool.NotificationAccessGate { true }
        assertTrue(NotificationTool.checkAccess(gate) is NotificationTool.GateResult.Enabled)
    }

    @Test
    fun `redact truncates long text and keeps short text`() {
        val long = NotificationTool.NotificationItem("pkg", "t".repeat(300), "x".repeat(50), now)
        val redacted = NotificationTool.redact(long, maxChars = 200)
        assertEquals(201, redacted.title.length)
        assertTrue(redacted.title.endsWith("…"))
        assertEquals("x".repeat(50), redacted.text)
    }
}
