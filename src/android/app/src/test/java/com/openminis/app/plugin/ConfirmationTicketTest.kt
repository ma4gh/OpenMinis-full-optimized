package com.openminis.app.plugin

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [H4/H5] 宿主确认票据的 JVM 单元测试。纯逻辑，无 Android 框架。
 * 核心不变量：模型自己填 confirm / 抄票据 id 都执行不了，只有用户
 * 在对话框里点了确认的那一张票据、那一次原样调用才能执行。
 */
class ConfirmationTicketTest {

    @Before
    fun setUp() {
        ConfirmationTicketCenter.resetForTest()
    }

    @After
    fun tearDown() {
        ConfirmationTicketCenter.resetForTest()
    }

    @Test
    fun `issued ticket is pending and visible`() {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.app", "将打开应用",
        )
        assertTrue(ticket.id.isNotBlank())
        assertEquals(ticket, ConfirmationTicketCenter.pendingTicket(ticket.id))
        assertTrue(ConfirmationTicketCenter.pendingTickets.value.containsKey(ticket.id))
        assertFalse(ticket.isExpired(System.currentTimeMillis()))
    }

    @Test
    fun `ticket ids are unique`() {
        val a = ConfirmationTicketCenter.issue("clipboard", "clipboard.write", "剪贴板", "写剪贴板")
        val b = ConfirmationTicketCenter.issue("clipboard", "clipboard.write", "剪贴板", "写剪贴板")
        assertNotEquals(a.id, b.id)
    }

    @Test
    fun `pending ticket cannot be consumed - model replay before user confirms fails`() {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.app", "将打开应用",
        )
        // 用户还没点确认：模型从工具结果里抄到 id 拿去重调也执行不了。
        assertFalse(
            ConfirmationTicketCenter.validateAndConsume(ticket.id, ticket.bindingKey),
        )
        assertNotNull(ConfirmationTicketCenter.pendingTicket(ticket.id))
    }

    @Test
    fun `approved ticket works exactly once`() {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.app", "将打开应用",
        )
        assertTrue(ConfirmationTicketCenter.approve(ticket.id))
        assertTrue(ConfirmationTicketCenter.validateAndConsume(ticket.id, ticket.bindingKey))
        // 重放同一张票据：第二次消费失败。
        assertFalse(
            ConfirmationTicketCenter.validateAndConsume(ticket.id, ticket.bindingKey),
        )
        assertNull(ConfirmationTicketCenter.pendingTicket(ticket.id))
    }

    @Test
    fun `denied ticket cannot be consumed`() {
        val ticket = ConfirmationTicketCenter.issue(
            "system_settings", "settings.write", "brightness=80", "改亮度",
        )
        assertTrue(ConfirmationTicketCenter.deny(ticket.id))
        assertFalse(
            ConfirmationTicketCenter.validateAndConsume(ticket.id, ticket.bindingKey),
        )
        // 拒绝后不能再改成确认。
        assertFalse(ConfirmationTicketCenter.approve(ticket.id))
    }

    @Test
    fun `wrong binding key cannot consume the ticket`() {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.a", "打开 A",
        )
        assertTrue(ConfirmationTicketCenter.approve(ticket.id))
        // 换了目标（另一个应用）的调用拿这张票据来调：绑定对不上。
        val otherBinding = ConfirmationTicketCenter.bindingKey(
            "app_manager", "app.launch", "com.example.b",
        )
        assertFalse(ConfirmationTicketCenter.validateAndConsume(ticket.id, otherBinding))
        // 原绑定还能用一次（上面那次没消费掉）。
        assertTrue(ConfirmationTicketCenter.validateAndConsume(ticket.id, ticket.bindingKey))
    }

    @Test
    fun `expired ticket cannot be consumed`() {
        val ticket = ConfirmationTicketCenter.issue(
            "clipboard", "clipboard.write", "剪贴板", "写剪贴板", ttlMs = 1L,
        )
        Thread.sleep(10)
        assertFalse(
            ConfirmationTicketCenter.validateAndConsume(ticket.id, ticket.bindingKey),
        )
    }

    @Test
    fun `awaitDecision returns approved after user confirms`() = runBlocking {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.app", "将打开应用",
        )
        val waiting = async { ConfirmationTicketCenter.awaitDecision(ticket.id) }
        delay(50)
        assertTrue(ConfirmationTicketCenter.approve(ticket.id))
        assertEquals(ConfirmationTicketCenter.Decision.APPROVED, waiting.await())
    }

    @Test
    fun `awaitDecision returns denied after user denies`() = runBlocking {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.app", "将打开应用",
        )
        val waiting = async { ConfirmationTicketCenter.awaitDecision(ticket.id) }
        delay(50)
        assertTrue(ConfirmationTicketCenter.deny(ticket.id))
        assertEquals(ConfirmationTicketCenter.Decision.DENIED, waiting.await())
    }

    @Test
    fun `awaitDecision on an already approved ticket returns at once`() = runBlocking {
        val ticket = ConfirmationTicketCenter.issue(
            "app_manager", "app.launch", "com.example.app", "将打开应用",
        )
        ConfirmationTicketCenter.approve(ticket.id)
        assertEquals(
            ConfirmationTicketCenter.Decision.APPROVED,
            ConfirmationTicketCenter.awaitDecision(ticket.id),
        )
    }

    @Test
    fun `awaitDecision on an unknown ticket is denied`() = runBlocking {
        assertEquals(
            ConfirmationTicketCenter.Decision.DENIED,
            ConfirmationTicketCenter.awaitDecision("no-such-ticket"),
        )
    }

    @Test
    fun `needs-confirmation json round-trips through the parser`() {
        val ticket = ConfirmationTicketCenter.issue(
            "system_settings", "settings.write", "volume=50", "改音量",
        )
        val json = ConfirmationTicketCenter.needsConfirmationJson(ticket)
        assertEquals(ticket.id, ConfirmationTicketCenter.parseNeedsConfirmation(json))
        val parsed = JSONObject(json)
        assertFalse(parsed.optBoolean("ok", true))
        assertTrue(parsed.optBoolean("needs_confirmation", false))
        assertEquals("system_settings", parsed.optString("tool"))
        assertEquals("settings.write", parsed.optString("action"))
        assertNull(ConfirmationTicketCenter.parseNeedsConfirmation("""{"ok":true}"""))
        assertNull(ConfirmationTicketCenter.parseNeedsConfirmation("not json"))
        assertNull(ConfirmationTicketCenter.parseNeedsConfirmation(null))
    }

    @Test
    fun `plugin binding key depends on the args`() {
        val a = ConfirmationTicketCenter.pluginBindingKey(
            "minis.files", "plugin.execute", """{"path":"/a"}""",
        )
        val b = ConfirmationTicketCenter.pluginBindingKey(
            "minis.files", "plugin.execute", """{"path":"/b"}""",
        )
        assertNotEquals(a, b)
        // 宿主重调时补了票据 id，去掉它再算摘要要和原来一致。
        val withTicket = ConfirmationTicketCenter.argsWithoutTicket(
            """{"path":"/a","confirmation_ticket":"t-1"}""",
        )
        assertEquals(
            a,
            ConfirmationTicketCenter.pluginBindingKey("minis.files", "plugin.execute", withTicket),
        )
    }

    @Test
    fun `purgeExpired drops stale pending tickets`() {
        val stale = ConfirmationTicketCenter.issue(
            "clipboard", "clipboard.write", "剪贴板", "写剪贴板", ttlMs = 1L,
        )
        val fresh = ConfirmationTicketCenter.issue(
            "clipboard", "clipboard.write", "剪贴板", "写剪贴板",
        )
        Thread.sleep(10)
        ConfirmationTicketCenter.purgeExpired()
        assertNull(ConfirmationTicketCenter.pendingTicket(stale.id))
        assertNotNull(ConfirmationTicketCenter.pendingTicket(fresh.id))
    }
}
