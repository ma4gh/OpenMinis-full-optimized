package com.openminis.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ScriptRunner 的 JVM 单元测试。
 * 纯逻辑，不派生进程、不碰沙箱。
 */
class ScriptRunnerTest {

    @Test
    fun `buildCommand dispatches by language`() {
        assertEquals(
            listOf("python3", "scripts/main.py", "a"),
            ScriptRunner.buildCommand("python3", "scripts/main.py", listOf("a")),
        )
        assertEquals(
            listOf("node", "scripts/app.js"),
            ScriptRunner.buildCommand("node", "scripts/app.js"),
        )
        assertEquals(
            listOf("bash", "scripts/run.sh"),
            ScriptRunner.buildCommand("bash", "scripts/run.sh"),
        )
        assertEquals(
            listOf("go", "run", "scripts/main.go"),
            ScriptRunner.buildCommand("go", "scripts/main.go"),
        )
        assertEquals(
            listOf("ls", "-la"),
            ScriptRunner.buildCommand("sandbox", "ls -la"),
        )
        assertNull(ScriptRunner.buildCommand("none", "scripts/main.py"))
    }

    @Test
    fun `ts is not run directly`() {
        assertNull(ScriptRunner.buildCommand("node", "scripts/app.ts"))
        assertEquals(
            listOf("npx", "tsx", "scripts/app.ts"),
            ScriptRunner.transpileCommand("scripts/app.ts"),
        )
        assertNull(ScriptRunner.transpileCommand("scripts/app.js"))
    }

    @Test
    fun `wrong suffix for runtime is rejected`() {
        assertNull(ScriptRunner.buildCommand("python3", "scripts/app.js"))
        assertNull(ScriptRunner.buildCommand("bash", "scripts/main.py"))
    }

    @Test
    fun `truncateOutput keeps short text and cuts long text`() {
        val (short, cutShort) = ScriptRunner.truncateOutput("hello")
        assertEquals("hello", short)
        assertFalse(cutShort)
        val long = "x".repeat(ScriptRunner.MAX_OUTPUT_CHARS + 100)
        val (cut, wasCut) = ScriptRunner.truncateOutput(long)
        assertEquals(ScriptRunner.MAX_OUTPUT_CHARS, cut.length)
        assertTrue(wasCut)
    }

    @Test
    fun `checkRuntime reports missing runtime clearly`() {
        val errors = ScriptRunner.checkRuntime("python3", "scripts/main.py", mapOf("node" to "22"))
        assertEquals(1, errors.size)
        assertTrue(errors[0].contains("python3"))
        assertTrue(ScriptRunner.checkRuntime("python3", "scripts/main.py", mapOf("python3" to "3.12")).isEmpty())
        assertTrue(ScriptRunner.checkRuntime("none", null, emptyMap()).isEmpty())
    }

    @Test
    fun `checkRuntime flags missing ts transpiler`() {
        val errors = ScriptRunner.checkRuntime("node", "scripts/app.ts", mapOf("node" to "22"))
        assertTrue(errors.any { it.contains("tsx") })
        assertTrue(
            ScriptRunner.checkRuntime("node", "scripts/app.ts", mapOf("node" to "22", "tsx" to "4")).isEmpty(),
        )
    }

    @Test
    fun `checkEntryMatchesRuntime rejects mismatches`() {
        assertNull(ScriptRunner.checkEntryMatchesRuntime("python3", "scripts/main.py"))
        assertTrue(ScriptRunner.checkEntryMatchesRuntime("node", "scripts/main.py") != null)
        assertNull(ScriptRunner.checkEntryMatchesRuntime("sandbox", "ls -la"))
        assertTrue(ScriptRunner.checkEntryMatchesRuntime("python3", null) != null)
    }

    @Test
    fun `ScriptResult success and summary`() {
        val ok = ScriptRunner.ScriptResult(0, "done", "", timedOut = false, offloaded = false, offloadPath = null, durationMs = 12)
        assertTrue(ok.isSuccess())
        assertEquals("done", ok.summaryForModel())
        val failed = ScriptRunner.ScriptResult(1, "out", "boom", timedOut = false, offloaded = true, offloadPath = "offloads/x/stdout.txt", durationMs = 5)
        assertFalse(failed.isSuccess())
        assertTrue(failed.summaryForModel().contains("offloads/x/stdout.txt"))
        val timedOut = ScriptRunner.ScriptResult(124, "", "", timedOut = true, offloaded = false, offloadPath = null, durationMs = 30_000)
        assertTrue(timedOut.summaryForModel().contains("超时"))
    }
}
