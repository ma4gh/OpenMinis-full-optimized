package com.openminis.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PluginPackage（Minis 自有插件包格式）的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。
 */
class PluginPackageTest {

    private val minimalJson = """{"id":"minis.example.x","name":"X","version":"1.0.0","author":"Minis","description":"d","entry":"skill","tools":[],"provides":[],"requires":[],"permissions":[],"risk":"READ_ONLY","schemaVersion":1,"kind":"tool","runtime":"none","timeoutMs":30000,"needsNetwork":false,"fileAccess":[]}"""

    @Test
    fun `parse minimal manifest round-trips`() {
        val m = PluginPackage.parseManifestJson(minimalJson)
        assertEquals("minis.example.x", m?.id)
        assertEquals("1.0.0", m?.version.toString())
        assertEquals("none", m?.runtime)
        assertFalse(m?.needsNetwork ?: true)
        assertTrue(m?.isWellFormed() ?: false)
    }

    @Test
    fun `parse script manifest keeps runtime and entryFile`() {
        val json = """{"id":"minis.example.py","name":"P","version":"0.1.0","author":"A","description":"d","entry":"script","tools":["t"],"provides":[],"requires":[],"permissions":[],"risk":"READ_ONLY","schemaVersion":1,"kind":"tool","runtime":"python3","entryFile":"scripts/main.py","timeoutMs":10000,"needsNetwork":false,"fileAccess":["workspace/inbox"]}"""
        val m = PluginPackage.parseManifestJson(json)
        assertEquals("python3", m?.runtime)
        assertEquals("scripts/main.py", m?.entryFile)
        assertEquals(10_000, m?.timeoutMs)
        assertTrue(m?.isWellFormed() ?: false)
    }

    @Test
    fun `toManifestJson then parse is stable`() {
        val m = PluginPackage.parseManifestJson(minimalJson)!!
        val again = PluginPackage.parseManifestJson(PluginPackage.toManifestJson(m))
        assertEquals(m, again)
    }

    @Test
    fun `parse rejects missing version`() {
        assertNull(PluginPackage.parseManifestJson("""{"id":"x","name":"X","author":"A","description":"d"}"""))
    }

    @Test
    fun `parse rejects malformed plugin ids`() {
        for (badId in listOf("../evil", "Bad Id", "UPPER", ".hidden", "-dash", "", "minis/x", "minis example")) {
            val json = minimalJson.replace("\"minis.example.x\"", "\"$badId\"")
            assertNull("expected null for id: $badId", PluginPackage.parseManifestJson(json))
        }
    }

    @Test
    fun `plugin id shape accepts lowercase dotted names`() {
        assertTrue(PluginDefinition.isValidPluginId("minis.example.x"))
        assertTrue(PluginDefinition.isValidPluginId("a"))
        assertTrue(PluginDefinition.isValidPluginId("minis.tools-2_x"))
        assertFalse(PluginDefinition.isValidPluginId("Minis.Tools"))
        assertFalse(PluginDefinition.isValidPluginId("minis/tools"))
        // 注：`minis..x` 按正则合法（`..` 只在 entryFile 路径语境才禁），id 本身不禁双点。
    }

    @Test
    fun `validate accepts scripts and rejects host-loadable artifacts`() {
        val ok = PluginPackage.validatePackageEntries(
            listOf("manifest.json", "SKILL.md", "scripts/main.py", "scripts/app.js", "scripts/run.sh", "bin/worker"),
        )
        assertTrue(ok.isEmpty())
        val bad = PluginPackage.validatePackageEntries(
            listOf("manifest.json", "SKILL.md", "lib/evil.so", "app.apk"),
        )
        assertTrue(bad.any { it.contains("evil.so") })
        assertTrue(bad.any { it.contains("app.apk") })
    }

    @Test
    fun `validate rejects traversal and absolute paths`() {
        val bad = PluginPackage.validatePackageEntries(
            listOf("manifest.json", "SKILL.md", "../escape.md", "/abs.md"),
        )
        assertEquals(2, bad.size)
    }

    @Test
    fun `validate requires manifest and an entry`() {
        val bad = PluginPackage.validatePackageEntries(listOf("README.md"))
        assertTrue(bad.any { it.contains("manifest.json") })
        assertTrue(bad.any { it.contains("SKILL.md") })
    }

    @Test
    fun `validate rejects unknown suffixes`() {
        val bad = PluginPackage.validatePackageEntries(
            listOf("manifest.json", "SKILL.md", "data.bin.exe"),
        )
        assertTrue(bad.isNotEmpty())
    }

    @Test
    fun `inferRuntime maps suffix to runtime`() {
        assertEquals("python3", PluginPackage.inferRuntime("scripts/main.py"))
        assertEquals("node", PluginPackage.inferRuntime("scripts/app.js"))
        assertEquals("bash", PluginPackage.inferRuntime("scripts/run.sh"))
        assertEquals("go", PluginPackage.inferRuntime("scripts/main.go"))
        assertEquals("sandbox", PluginPackage.inferRuntime("bin/worker"))
        assertNull(PluginPackage.inferRuntime("notes.md"))
    }

    @Test
    fun `ill-formed manifest fails checks`() {
        val m = PluginPackage.parseManifestJson(minimalJson)!!
        assertFalse(m.copy(runtime = "python3", entryFile = null).isWellFormed())
        assertFalse(m.copy(timeoutMs = 999_999).isWellFormed())
        assertFalse(m.copy(fileAccess = listOf("/etc/passwd")).isWellFormed())
        assertFalse(m.copy(fileAccess = listOf("../escape")).isWellFormed())
    }
}
