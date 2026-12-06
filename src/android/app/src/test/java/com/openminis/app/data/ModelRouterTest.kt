package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ModelRouter 的 JVM 单元测试。纯逻辑，无 Android 框架。
 * 注意：ModelRouter 是 object 单例，状态跨测试共享，每个
 * 测试开头都调 reset() 隔离。
 */
class ModelRouterTest {

    @Test
    fun `summary and title go fast`() {
        ModelRouter.reset()
        assertEquals(ModelRouter.ModelTier.FAST, ModelRouter.route(ModelRouter.TaskKind.SUMMARY, true).tier)
        assertEquals(ModelRouter.ModelTier.FAST, ModelRouter.route(ModelRouter.TaskKind.TITLE, true).tier)
    }

    @Test
    fun `reasoning and coding go strong when available`() {
        ModelRouter.reset()
        assertEquals(ModelRouter.ModelTier.STRONG, ModelRouter.route(ModelRouter.TaskKind.REASONING, true).tier)
        assertEquals(ModelRouter.ModelTier.STRONG, ModelRouter.route(ModelRouter.TaskKind.CODING, true).tier)
    }

    @Test
    fun `no strong model falls back to fast with reason`() {
        ModelRouter.reset()
        val route = ModelRouter.route(ModelRouter.TaskKind.CODING, strongAvailable = false)
        assertEquals(ModelRouter.ModelTier.FAST, route.tier)
        assertFalse(route.downgraded)
        assertTrue(route.reason.contains("无强模型"))
    }

    @Test
    fun `failure downgrades once then normal routing resumes`() {
        ModelRouter.reset()
        ModelRouter.recordFailure(ModelRouter.ModelTier.STRONG)
        val first = ModelRouter.route(ModelRouter.TaskKind.CODING, true)
        assertEquals(ModelRouter.ModelTier.FAST, first.tier)
        assertTrue(first.downgraded)
        // 只降级一次：下一次路由恢复正常。
        val second = ModelRouter.route(ModelRouter.TaskKind.CODING, true)
        assertEquals(ModelRouter.ModelTier.STRONG, second.tier)
        assertFalse(second.downgraded)
    }

    @Test
    fun `downgrade is per task`() {
        ModelRouter.reset()
        ModelRouter.recordFailure(ModelRouter.ModelTier.STRONG)
        val coding = ModelRouter.route(ModelRouter.TaskKind.CODING, true)
        assertTrue(coding.downgraded)
        // CODING 消耗了降级，REASONING 不受影响，仍降级一次（它自己的名额）。
        val reasoning = ModelRouter.route(ModelRouter.TaskKind.REASONING, true)
        assertTrue(reasoning.downgraded)
    }

    @Test
    fun `clearFailure restores strong routing`() {
        ModelRouter.reset()
        ModelRouter.recordFailure(ModelRouter.ModelTier.STRONG)
        ModelRouter.clearFailure(ModelRouter.ModelTier.STRONG)
        val route = ModelRouter.route(ModelRouter.TaskKind.CODING, true)
        assertEquals(ModelRouter.ModelTier.STRONG, route.tier)
        assertFalse(route.downgraded)
    }

    @Test
    fun `fallback order is strong then fast`() {
        assertEquals(
            listOf(ModelRouter.ModelTier.STRONG, ModelRouter.ModelTier.FAST),
            ModelRouter.fallbackOrder(),
        )
    }

    // ── 任务 5：循环里的降级消费 ──────────────────────────────────

    @Test
    fun `tool-call downgrade fires once per strong failure streak`() {
        // 循环 catch 里的用法：上一轮失败记过 STRONG、之后没成功过，
        // 下一次 TOOL_CALL 路由就降级一次（调用方据此跳过同家重试
        // ladder）；第二次路由不再降级，直到再失败或成功清掉。
        ModelRouter.reset()
        ModelRouter.recordFailure(ModelRouter.ModelTier.STRONG)
        val first = ModelRouter.route(ModelRouter.TaskKind.TOOL_CALL, true)
        assertEquals(ModelRouter.ModelTier.FAST, first.tier)
        assertTrue(first.downgraded)
        val second = ModelRouter.route(ModelRouter.TaskKind.TOOL_CALL, true)
        assertEquals(ModelRouter.ModelTier.STRONG, second.tier)
        assertFalse(second.downgraded)
        // 成功清掉后，下一次失败又能再降级一次。
        ModelRouter.clearFailure(ModelRouter.ModelTier.STRONG)
        ModelRouter.recordFailure(ModelRouter.ModelTier.STRONG)
        assertTrue(ModelRouter.route(ModelRouter.TaskKind.TOOL_CALL, true).downgraded)
        ModelRouter.reset()
    }

    @Test
    fun `summary and title always route fast`() {
        assertEquals(ModelRouter.ModelTier.FAST, ModelRouter.route(ModelRouter.TaskKind.SUMMARY, true).tier)
        assertEquals(ModelRouter.ModelTier.FAST, ModelRouter.route(ModelRouter.TaskKind.TITLE, true).tier)
        assertEquals(ModelRouter.ModelTier.FAST, ModelRouter.route(ModelRouter.TaskKind.SUMMARY, false).tier)
    }

    @Test
    fun `loop wires record-clear and summary fast provider`() {
        val src = java.io.File("src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt").readText()
        assertTrue(src.contains("ModelRouter.recordFailure("))
        assertTrue(src.contains("ModelRouter.clearFailure("))
        assertTrue(src.contains("resolveSummaryFastProvider()"))
        assertTrue(src.contains("routeForTask("))
        assertTrue(src.contains("TaskKind.SUMMARY"))
        assertTrue(src.contains("skipping same-model retry ladder"))
    }
}
