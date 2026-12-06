package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ProactiveGate 的 JVM 单元测试。纯逻辑，无 Android 框架。 */
class ProactiveGateTest {

    private fun ownerDirect() = ProactiveGate.GateInput(
        source = "user_chat",
        addressedDirectly = true,
        senderIsOwner = true,
        isFollowUpOnLiveTask = false,
        assessmentPassed = true,
    )

    private fun inferredPassed() = ProactiveGate.GateInput(
        source = "notification",
        addressedDirectly = false,
        senderIsOwner = false,
        isFollowUpOnLiveTask = false,
        assessmentPassed = true,
    )

    @Test
    fun `owner direct request is explicit and accepted in every mode`() {
        assertEquals(ProactiveGate.Strength.EXPLICIT, ProactiveGate.strengthOf(ownerDirect()))
        for (mode in ProactiveGate.AcceptMode.entries) {
            assertEquals(ProactiveGate.Decision.ACCEPT, ProactiveGate.decide(ownerDirect(), mode))
        }
        assertTrue(ProactiveGate.mayAct(ProactiveGate.Decision.ACCEPT))
    }

    @Test
    fun `owner follow-up on live task is explicit`() {
        val input = ownerDirect().copy(addressedDirectly = false, isFollowUpOnLiveTask = true)
        assertEquals(ProactiveGate.Strength.EXPLICIT, ProactiveGate.strengthOf(input))
    }

    @Test
    fun `unlisted bot unaddressed message is not admitted`() {
        val input = inferredPassed().copy(assessmentPassed = false, senderIsBot = true)
        assertEquals(ProactiveGate.Strength.NOT_ADMITTED, ProactiveGate.strengthOf(input))
        assertEquals(ProactiveGate.Decision.IGNORE, ProactiveGate.decide(input, ProactiveGate.AcceptMode.AUTO))
        assertFalse(ProactiveGate.mayAct(ProactiveGate.Decision.IGNORE))
    }

    @Test
    fun `inferred candidate in observe mode is recorded not acted on`() {
        val d = ProactiveGate.decide(inferredPassed(), ProactiveGate.AcceptMode.OBSERVE)
        assertEquals(ProactiveGate.Decision.RECORD_WOULD_ACCEPT, d)
        assertFalse(ProactiveGate.mayAct(d))
    }

    @Test
    fun `inferred candidate in auto mode is accepted, in off mode ignored`() {
        assertEquals(
            ProactiveGate.Decision.ACCEPT_INFERRED,
            ProactiveGate.decide(inferredPassed(), ProactiveGate.AcceptMode.AUTO),
        )
        assertEquals(
            ProactiveGate.Decision.IGNORE,
            ProactiveGate.decide(inferredPassed(), ProactiveGate.AcceptMode.OFF),
        )
    }

    @Test
    fun `inferred candidate with failed assessment is ignored even in auto`() {
        val input = inferredPassed().copy(assessmentPassed = false, addressedDirectly = true)
        assertEquals(ProactiveGate.Decision.IGNORE, ProactiveGate.decide(input, ProactiveGate.AcceptMode.AUTO))
    }
}
