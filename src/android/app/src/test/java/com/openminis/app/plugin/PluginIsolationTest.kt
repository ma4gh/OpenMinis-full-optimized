package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginKind
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import com.openminis.app.plugin.PluginDefinition.PluginSource
import com.openminis.app.plugin.PluginDefinition.SemVer
import com.openminis.app.plugin.PluginIsolation.CallOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PluginIsolation 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。
 */
class PluginIsolationTest {

    private fun registryWith(id: String): PluginRegistry {
        val registry = PluginRegistry()
        registry.register(
            PluginManifest(
                PluginId(id), id, SemVer(1, 0, 0), "d", PluginKind.TOOL,
                PluginSource.USER, provides = listOf("tools.$id"),
            ),
        )
        return registry
    }

    @Test
    fun `successful call returns value`() {
        val registry = registryWith("minis.a")
        val out = PluginIsolation.runCall(PluginId("minis.a"), registry, PluginIsolation.TurnBudget()) { 42 }
        assertEquals(CallOutcome.Success(42), out)
    }

    @Test
    fun `crashing plugin is quarantined and others keep working`() {
        val registry = registryWith("minis.a")
        registry.register(
            PluginManifest(
                PluginId("minis.b"), "minis.b", SemVer(1, 0, 0), "d", PluginKind.TOOL,
                PluginSource.USER, provides = listOf("tools.b"),
            ),
        )
        val out = PluginIsolation.runCall(PluginId("minis.a"), registry, PluginIsolation.TurnBudget()) { throw RuntimeException("boom") }
        assertTrue(out is CallOutcome.Failed)
        assertEquals("boom", registry.failedReason(PluginId("minis.a")))
        assertTrue(registry.isUsable(PluginId("minis.b")))
        val again = PluginIsolation.runCall(PluginId("minis.a"), registry, PluginIsolation.TurnBudget()) { 1 }
        assertTrue(again is CallOutcome.Failed)
        assertEquals(PluginIsolation.FailureKind.QUARANTINED, (again as CallOutcome.Failed).kind)
    }

    @Test
    fun `budget exceeded denies without calling the plugin`() {
        val registry = registryWith("minis.a")
        val budget = PluginIsolation.TurnBudget(PluginIsolation.CallBudget(maxCallsPerTurn = 1))
        PluginIsolation.runCall(PluginId("minis.a"), registry, budget) { 1 }
        var called = false
        val out = PluginIsolation.runCall(PluginId("minis.a"), registry, budget) { called = true; 2 }
        assertTrue(out is CallOutcome.Denied)
        assertEquals(PluginIsolation.FailureKind.BUDGET_EXCEEDED, (out as CallOutcome.Denied).kind)
        assertFalse(called)
    }

    @Test
    fun `undeclared permission is denied`() {
        val out = PluginIsolation.checkDeclaredPermission(
            listOf("android.permission.QUERY_ALL_PACKAGES"),
            "android.permission.READ_SMS",
        )
        assertTrue(out is CallOutcome.Denied)
        assertEquals(PluginIsolation.FailureKind.PERMISSION_DENIED, (out as CallOutcome.Denied).kind)
    }

    @Test
    fun `sensitive action needs a host confirmation ticket`() {
        val id = PluginId("minis.a")
        assertTrue(PluginIsolation.checkConsent(null, id, "file.delete") is CallOutcome.Denied)
        // [H4/H5] 模型自己填的布尔值不再算数：userConfirmedThisCall=true
        // 只是模型的一面之词，必须有宿主发的票据才放行。
        val boolOnly = PluginIsolation.ConsentToken(id, "file.delete", userConfirmedThisCall = true)
        assertTrue(PluginIsolation.checkConsent(boolOnly, id, "file.delete") is CallOutcome.Denied)
        // 用户还没点确认的票据（PENDING）也不放行：模型从工具结果里抄到
        // 票据 id 拿去重调，校验同样失败。
        val ticket = ConfirmationTicketCenter.issue(
            "minis.a", "file.delete", "/var/minis/workspace/x", "删除文件 x",
        )
        val pending = PluginIsolation.ConsentToken(
            id, "file.delete", userConfirmedThisCall = false,
            ticketId = ticket.id, bindingKey = ticket.bindingKey,
        )
        assertTrue(PluginIsolation.checkConsent(pending, id, "file.delete") is CallOutcome.Denied)
        // 用户在对话框里点了确认，票据变成 APPROVED：正好放行一次。
        assertTrue(ConfirmationTicketCenter.approve(ticket.id))
        assertTrue(PluginIsolation.checkConsent(pending, id, "file.delete") is CallOutcome.Success)
        assertTrue(PluginIsolation.checkConsent(pending, id, "file.delete") is CallOutcome.Denied)
        // 另一张票据绑的是 file.delete，拿去调 file.move 对不上绑定。
        val ticket2 = ConfirmationTicketCenter.issue(
            "minis.a", "file.delete", "/var/minis/workspace/x", "删除文件 x",
        )
        assertTrue(ConfirmationTicketCenter.approve(ticket2.id))
        val wrongAction = PluginIsolation.ConsentToken(
            id, "file.move", userConfirmedThisCall = false,
            ticketId = ticket2.id, bindingKey = ticket2.bindingKey,
        )
        assertTrue(PluginIsolation.checkConsent(wrongAction, id, "file.move") is CallOutcome.Denied)
        ConfirmationTicketCenter.resetForTest()
    }

    @Test
    fun `turn budget counts calls`() {
        val budget = PluginIsolation.TurnBudget(PluginIsolation.CallBudget(maxCallsPerTurn = 2))
        assertTrue(budget.take())
        assertTrue(budget.take())
        assertFalse(budget.take())
        assertEquals(2, budget.usedCalls())
    }

    // ---- 插件权限边界（2026-12-06 用户定：禁区运行时拦截） ----

    @Test
    fun `provider forbidden action is denied before running`() {
        val registry = registryWith("minis.a")
        var ran = false
        val out = PluginIsolation.runGuardedCall(
            PluginId("minis.a"), registry, PluginIsolation.TurnBudget(),
            action = "provider.apiKey.read",
        ) { ran = true; 42 }
        assertTrue(out is CallOutcome.Denied)
        assertEquals(PluginIsolation.FailureKind.PROVIDER_FORBIDDEN, (out as CallOutcome.Denied).kind)
        assertFalse(ran)
    }

    @Test
    fun `provider forbidden target is denied even for innocent action`() {
        val out = PluginIsolation.checkProviderBoundary("config.read", target = "apikey_1234")
        assertTrue(out is CallOutcome.Denied)
        assertEquals(PluginIsolation.FailureKind.PROVIDER_FORBIDDEN, (out as CallOutcome.Denied).kind)
    }

    @Test
    fun `allowed action passes the boundary gate`() {
        val registry = registryWith("minis.a")
        val out = PluginIsolation.runGuardedCall(
            PluginId("minis.a"), registry, PluginIsolation.TurnBudget(),
            action = "files.scan",
        ) { 42 }
        assertEquals(CallOutcome.Success(42), out)
    }
}
