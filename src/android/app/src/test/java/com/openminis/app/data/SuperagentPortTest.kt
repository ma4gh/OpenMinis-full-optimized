package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SuperagentDomain / SuperagentPrompts / SuperagentExecution / SuperagentPanel 的 JVM 单元测试。纯逻辑。 */
class SuperagentPortTest {

    @Test
    fun `accepting same trigger twice creates one ticket`() {
        assertTrue(SuperagentDomain.shouldCreateTicket("t1", emptySet()))
        assertFalse(SuperagentDomain.shouldCreateTicket("t1", setOf("t1")))
    }

    @Test
    fun `one eval at a time per thread`() {
        assertFalse(SuperagentDomain.canStartEval(threadHasRunningEval = true))
        assertTrue(SuperagentDomain.canStartEval(threadHasRunningEval = false))
    }

    @Test
    fun `fan-out grants no authority and policy change only notifies affected tickets`() {
        assertFalse(SuperagentDomain.fanOutGrantsAuthority())
        val ticket = SuperagentDomain.Ticket(
            id = "k1",
            mandate = SuperagentDomain.Mandate(
                policyVersion = "v3", scope = "repo", strength = SuperagentDomain.Strength.INFERRED,
                matchedRules = listOf("r1"), senderId = "u1", source = "user_chat",
            ),
            channelIds = listOf("c1"),
        )
        assertTrue(SuperagentDomain.isAffectedByPolicyChange(ticket, setOf("r1"), modeChanged = false))
        assertFalse(SuperagentDomain.isAffectedByPolicyChange(ticket, setOf("r9"), modeChanged = false))
        assertTrue(SuperagentDomain.isAffectedByPolicyChange(ticket, setOf("r9"), modeChanged = true))
    }

    @Test
    fun `prompt assembly follows dsh order and skips blank parts`() {
        val assembled = SuperagentPrompts.assemble(
            mapOf(
                SuperagentPrompts.Part.POLICY to "policy text",
                SuperagentPrompts.Part.SHARED_AND_ROLE to "shared",
                SuperagentPrompts.Part.TEAM_SECTIONS to "  ",
                SuperagentPrompts.Part.ENVIRONMENT to "env",
            ),
        )
        assertEquals("shared\n\nenv\n\npolicy text", assembled)
        assertEquals(8, SuperagentPrompts.assemblyOrder().size)
        assertEquals(SuperagentPrompts.Part.POLICY, SuperagentPrompts.assemblyOrder().last())
    }

    @Test
    fun `delivery retry delay doubles and caps at one minute`() {
        assertEquals(2_000L, SuperagentExecution.deliveryRetryDelayMs(0))
        assertEquals(4_000L, SuperagentExecution.deliveryRetryDelayMs(1))
        assertEquals(60_000L, SuperagentExecution.deliveryRetryDelayMs(10))
    }

    @Test
    fun `transient failures are 408 429 5xx or network errors`() {
        assertTrue(SuperagentExecution.isTransientFailure(429, isNetworkError = false))
        assertTrue(SuperagentExecution.isTransientFailure(null, isNetworkError = true))
        assertFalse(SuperagentExecution.isTransientFailure(400, isNetworkError = false))
    }

    @Test
    fun `auto-apply only for own ready change under 200 lines`() {
        val ok = SuperagentExecution.DeliveryRequirements(
            isOwnChange = true, isReady = true, additionsPlusDeletions = 199,
        )
        assertTrue(ok.mayAutoApply())
        assertFalse(ok.copy(additionsPlusDeletions = 200).mayAutoApply())
        assertFalse(ok.copy(isReady = false).mayAutoApply())
    }

    @Test
    fun `panel sorts needs-person first and counts must match list length`() {
        val rows = listOf(
            SuperagentPanel.OverviewRow(id = "healthy", needsPersonNow = false, createdAtMs = 1L),
            SuperagentPanel.OverviewRow(id = "needs-me", needsPersonNow = true, createdAtMs = 2L),
        )
        assertEquals("needs-me", SuperagentPanel.sortOverview(rows).first().id)
        assertTrue(SuperagentPanel.countMatchesList(3, 3))
        assertFalse(SuperagentPanel.countMatchesList(3, 2))
    }
}
