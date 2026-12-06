package com.openminis.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PluginExamples（三个多语言示例插件）的 JVM 单元测试。
 * 纯逻辑，无 Android 框架、无沙箱、无网络。
 */
class PluginExamplesTest {

    @Test
    fun `all three examples validate clean`() {
        val results = PluginExamples.validateAll()
        assertEquals(3, results.size)
        for ((id, errors) in results) {
            assertTrue("示例 $id 校验失败：$errors", errors.isEmpty())
        }
    }

    @Test
    fun `examples cover python js and shell`() {
        val runtimes = PluginExamples.allExamples().map { it.manifest.runtime }.toSet()
        assertEquals(setOf("python3", "node", "bash"), runtimes)
    }

    @Test
    fun `manifest json round-trips for every example`() {
        for (example in PluginExamples.allExamples()) {
            val parsed = PluginPackage.parseManifestJson(example.manifestJson())
            assertEquals(example.manifest.id, parsed?.id)
            assertEquals(example.manifest.runtime, parsed?.runtime)
            assertEquals(example.manifest.entryFile, parsed?.entryFile)
        }
    }

    @Test
    fun `file organizer is python and reads only its declared dir`() {
        val ex = PluginExamples.fileOrganizer
        assertEquals("python3", ex.manifest.runtime)
        assertEquals("scripts/organize.py", ex.manifest.entryFile)
        assertEquals(listOf("workspace/inbox"), ex.manifest.fileAccess)
        assertTrue(ex.entrySource.contains("os.listdir"))
        assertTrue(ex.entrySource.contains("suggestions"))
    }

    @Test
    fun `web summary is js and does not need network`() {
        val ex = PluginExamples.webSummary
        assertEquals("node", ex.manifest.runtime)
        assertEquals("scripts/summarize.js", ex.manifest.entryFile)
        assertEquals(false, ex.manifest.needsNetwork)
        assertTrue(ex.entrySource.contains("process.argv"))
    }

    @Test
    fun `reminder plus is shell and only outputs json`() {
        val ex = PluginExamples.reminderPlus
        assertEquals("bash", ex.manifest.runtime)
        assertEquals("scripts/remind.sh", ex.manifest.entryFile)
        assertTrue(ex.entrySource.contains("reminder_create"))
        assertTrue(ex.entrySource.contains("#!/bin/bash"))
    }

    @Test
    fun `examples install into a fresh registry`() {
        val registry = PluginRegistry()
        for (example in PluginExamples.allExamples()) {
            val request = PluginInstaller.InstallRequest(
                source = PluginInstaller.InstallSource.LOCAL_FILE,
                location = "/tmp/${example.manifest.id}.zip",
                entryNames = example.entryNames,
                manifestJson = example.manifestJson(),
                expectedSha256 = null,
                actualSha256 = null,
                userConfirmedPermissions = true,
                availableRuntimes = mapOf("python3" to "3.12", "node" to "22", "bash" to "5.2"),
            )
            val result = PluginInstaller.install(request, registry)
            assertTrue("示例 ${example.manifest.id} 安装失败：$result", result is PluginInstaller.InstallResult.Success)
        }
        assertEquals(3, registry.size())
    }

    @Test
    fun `example entry files match their runtimes`() {
        for (example in PluginExamples.allExamples()) {
            val command = ScriptRunner.buildCommand(example.manifest.runtime, example.manifest.entryFile ?: "")
            assertTrue("示例 ${example.manifest.id} 的入口拼不出命令", command != null)
        }
    }
}
