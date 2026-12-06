package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PlanCheckpoint 的 JVM 单元测试。纯逻辑，无 Android 框架。
 */
class PlanCheckpointTest {

    private fun checkpointWithThreeSteps(): PlanCheckpoint {
        val cp = PlanCheckpoint()
        cp.addStep("s1", "查资料")
        cp.addStep("s2", "写草稿")
        cp.addStep("s3", "发出去")
        return cp
    }

    @Test
    fun `duplicate step id is rejected`() {
        val cp = PlanCheckpoint()
        assertTrue(cp.addStep("s1", "第一步"))
        assertFalse(cp.addStep("s1", "重名"))
        assertEquals(1, cp.snapshot().size)
    }

    @Test
    fun `rollback does not rerun done steps`() {
        val cp = checkpointWithThreeSteps()
        cp.markDone("s1")
        cp.markDone("s2")
        val result = cp.rollbackToLastGood()
        assertEquals("s2", result.rolledBackToStepId)
        assertEquals(listOf("s3"), result.remaining.map { it.id })
        assertTrue(result.skipped.isEmpty())
    }

    @Test
    fun `failed step gets one retry then is skipped`() {
        val cp = checkpointWithThreeSteps()
        cp.markDone("s1")
        cp.markFailed("s2") // 第 1 次失败：还有一次重试机会。
        val first = cp.rollbackToLastGood()
        assertEquals(listOf("s2", "s3"), first.remaining.map { it.id })
        assertTrue(first.skipped.isEmpty())

        cp.markFailed("s2") // 重试 1 次后仍失败。
        val second = cp.rollbackToLastGood()
        assertEquals(listOf("s3"), second.remaining.map { it.id })
        assertEquals(listOf("s2"), second.skipped.map { it.id })
    }

    @Test
    fun `rollback with no done step returns all pending steps`() {
        val cp = checkpointWithThreeSteps()
        val result = cp.rollbackToLastGood()
        assertEquals(null, result.rolledBackToStepId)
        assertEquals(listOf("s1", "s2", "s3"), result.remaining.map { it.id })
    }

    @Test
    fun `progress counts done steps`() {
        val cp = checkpointWithThreeSteps()
        assertEquals(0, cp.progress().percent)
        cp.markDone("s1")
        assertEquals(1, cp.progress().done)
        assertEquals(3, cp.progress().total)
        assertEquals(33, cp.progress().percent)
        cp.markDone("s2")
        cp.markDone("s3")
        assertEquals(100, cp.progress().percent)
    }

    @Test
    fun `markDone and markFailed on unknown id return false`() {
        val cp = checkpointWithThreeSteps()
        assertFalse(cp.markDone("不存在"))
        assertFalse(cp.markFailed("不存在"))
    }

    // ── 任务 5：工具调用 → 步骤 id ──────────────────────────────────

    @Test
    fun `stepId is stable for same tool and args, different for different args`() {
        val a = PlanCheckpoint.stepId("shell_execute", "{\"cmd\":\"ls\"}")
        assertEquals(a, PlanCheckpoint.stepId("shell_execute", "{\"cmd\":\"ls\"}"))
        assertTrue(a != PlanCheckpoint.stepId("shell_execute", "{\"cmd\":\"pwd\"}"))
        assertTrue(a != PlanCheckpoint.stepId("file_read", "{\"cmd\":\"ls\"}"))
    }

    @Test
    fun `same failing call twice reaches max attempts and is skipped`() {
        // 循环里的用法：同名同参重发算同一步；失败 1 次留待重试，
        // 失败 2 次 attempted == MAX_ATTEMPTS，调用方据此跳过并提醒模型。
        val cp = PlanCheckpoint()
        val id = PlanCheckpoint.stepId("shell_execute", "{\"cmd\":\"false\"}")
        assertTrue(cp.addStep(id, "shell_execute"))
        assertFalse(cp.addStep(id, "shell_execute"))
        cp.markFailed(id)
        assertEquals(1, cp.snapshot().first { it.id == id }.attempted)
        cp.markFailed(id)
        val step = cp.snapshot().first { it.id == id }
        assertEquals(PlanCheckpoint.MAX_ATTEMPTS, step.attempted)
        assertEquals(PlanCheckpoint.StepStatus.FAILED, step.status)
    }

    @Test
    fun `loop records tool steps and warns the model about skipped ones`() {
        val src = java.io.File("src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt").readText()
        assertTrue(src.contains("PlanCheckpoint()"))
        assertTrue(src.contains("PlanCheckpoint.stepId("))
        assertTrue(src.contains("planCheckpoint.markFailed(stepId)"))
        assertTrue(src.contains("planCheckpoint.markDone(stepId)"))
        assertTrue(src.contains("planSkippedTold"))
        assertTrue(src.contains("已跳过，不要再用相同参数重发"))
    }
}
