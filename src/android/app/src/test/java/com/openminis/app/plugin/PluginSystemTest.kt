package com.openminis.app.plugin

import com.openminis.app.plugin.PluginComposer.Bundle
import com.openminis.app.plugin.PluginComposer.PatchOp
import com.openminis.app.plugin.PluginComposer.Profile
import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginKind
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import com.openminis.app.plugin.PluginDefinition.PluginSource
import com.openminis.app.plugin.PluginDefinition.SemVer
import com.openminis.app.plugin.PluginEventBus.Domain
import com.openminis.app.plugin.PluginEventBus.PluginEvent
import com.openminis.app.plugin.PluginEventBus.Waterfall
import com.openminis.app.plugin.PluginEventBus.WaterfallResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 008 组合 / 发现 / 能力缝 / 事件总线 / 工具适配器的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。
 */
class PluginSystemTest {

    private fun manifest(id: String, provides: List<String> = emptyList()) = PluginManifest(
        PluginId(id), id, SemVer(1, 0, 0), "d", PluginKind.TOOL, PluginSource.USER,
        provides = provides,
    )

    private fun registryWith(vararg manifests: PluginManifest): PluginRegistry {
        val registry = PluginRegistry()
        for (m in manifests) registry.register(m)
        return registry
    }

    // ---- PluginComposer ----

    @Test
    fun `compose stacks bundles then profile then patches`() {
        val registry = registryWith(
            manifest("minis.a", listOf("tools.a")),
            manifest("minis.b", listOf("tools.b")),
            manifest("minis.c", listOf("tools.c")),
        )
        val out = PluginComposer.compose(
            bundles = listOf(Bundle("base", listOf("minis.a", "minis.b"))),
            profile = Profile("chat", plugins = listOf("minis.c")),
            patches = listOf(PatchOp.Disable(PluginId("minis.b"))),
            registry = registry,
        )
        assertEquals(
            listOf(PluginId("minis.a"), PluginId("minis.c")),
            out.enabledPlugins,
        )
        assertTrue(out.conflicts.isEmpty())
    }

    @Test
    fun `patch on missing plugin is a conflict not a crash`() {
        val registry = registryWith(manifest("minis.a"))
        val out = PluginComposer.compose(
            bundles = emptyList(),
            profile = Profile("chat"),
            patches = listOf(PatchOp.Disable(PluginId("minis.nope"))),
            registry = registry,
        )
        assertEquals(1, out.conflicts.size)
        assertTrue(out.enabledPlugins.isEmpty())
    }

    @Test
    fun `isConfigOnlyChange only allows config fields`() {
        assertTrue(PluginComposer.isConfigOnlyChange(listOf("enabled", "timeoutMs")))
        assertFalse(PluginComposer.isConfigOnlyChange(listOf("entryFile")))
        assertFalse(PluginComposer.isConfigOnlyChange(emptyList()))
    }

    // ---- PluginDiscovery ----

    @Test
    fun `mergeSources prefers user over bundled over builtin`() {
        val (merged, overridden) = PluginDiscovery.mergeSources(
            builtin = listOf(manifest("minis.a")),
            bundled = listOf(manifest("minis.a").copy(version = SemVer(1, 1, 0))),
            userInstalled = listOf(manifest("minis.a").copy(version = SemVer(2, 0, 0))),
        )
        assertEquals(1, merged.size)
        assertEquals("2.0.0", merged[0].manifest.version.toString())
        assertEquals(2, overridden.size)
    }

    @Test
    fun `search matches name description and services`() {
        val plugins = listOf(
            PluginDiscovery.DiscoveredPlugin(manifest("minis.a", listOf("tools.files.scan")), PluginSource.USER, true, SemVer(1, 0, 0)),
            PluginDiscovery.DiscoveredPlugin(manifest("minis.b"), PluginSource.USER, true, SemVer(1, 0, 0)),
        )
        assertEquals(1, PluginDiscovery.search(plugins, "files").size)
        assertEquals(2, PluginDiscovery.search(plugins, "").size)
    }

    @Test
    fun `downgrade is rejected by compatibility check`() {
        val problems = PluginDiscovery.checkCompatibility(
            candidate = manifest("minis.a").copy(schemaVersion = 1),
            installed = manifest("minis.a").copy(schemaVersion = 2),
        )
        assertTrue(problems.any { it.contains("不允许降级") })
    }

    // ---- CapabilitySeam ----

    @Test
    fun `buildSeams finds missing providers`() {
        val registry = registryWith(manifest("minis.a", listOf("fs.read")))
        val seams = CapabilitySeam.buildSeams(
            registry,
            mapOf("fs.read" to listOf("tool.read_file"), "shell.exec" to listOf("tool.shell")),
        )
        assertEquals(2, seams.size)
        assertTrue(seams.first { it.definition == "fs.read" }.isComplete())
        assertEquals(listOf("shell.exec"), CapabilitySeam.missingProviders(seams))
    }

    @Test
    fun `orphaned seam is neither provided nor consumed`() {
        val seam = CapabilitySeam.Seam("fs.read", null, emptyList())
        assertTrue(seam.isOrphaned())
        assertFalse(seam.isComplete())
    }

    // ---- PluginEventBus ----

    @Test
    fun `waterfall runs listeners in order when all call next`() {
        val flow = Waterfall("tools/pre-execute")
        val seen = mutableListOf<String>()
        flow.addListener("a") { _, next -> seen += "a"; next() }
        flow.addListener("b") { _, next -> seen += "b"; next() }
        val result = flow.run(PluginEvent(Domain.CAPABILITY, "tools/pre-execute"))
        assertEquals(WaterfallResult.Completed, result)
        assertEquals(listOf("a", "b"), seen)
    }

    @Test
    fun `waterfall short-circuits when a listener skips next`() {
        val flow = Waterfall("tools/pre-execute")
        val seen = mutableListOf<String>()
        flow.addListener("a") { _, _ -> seen += "a" }
        flow.addListener("b") { _, next -> seen += "b"; next() }
        val result = flow.run(PluginEvent(Domain.CAPABILITY, "tools/pre-execute"))
        assertTrue(result is WaterfallResult.ShortCircuited)
        assertEquals(0, (result as WaterfallResult.ShortCircuited).atIndex)
        assertEquals(listOf("a"), seen)
    }

    @Test
    fun `model-visible event without log entry is flagged`() {
        val problem = PluginEventBus.checkModelVisible(
            PluginEvent(Domain.SESSION, "user/message", modelVisible = true),
            hasLogEntry = false,
        )
        assertTrue(problem != null)
        assertNull(
            PluginEventBus.checkModelVisible(
                PluginEvent(Domain.SESSION, "user/message", modelVisible = true),
                hasLogEntry = true,
            ),
        )
    }

    // ---- PluginToolAdapter ----

    @Test
    fun `visibleTools only includes usable plugins and reports conflicts`() {
        val tools = listOf(
            PluginToolAdapter.PluginTool("minis.a", "list", "列出", risk = "READ_ONLY"),
            PluginToolAdapter.PluginTool("minis.b", "list", "列出", risk = "READ_ONLY"),
            PluginToolAdapter.PluginTool("minis.a", "list", "重复", risk = "READ_ONLY"),
        )
        val (visible, conflicts) = PluginToolAdapter.visibleTools(tools, setOf("minis.a", "minis.b"))
        assertEquals(2, visible.size)
        assertEquals(1, conflicts.size)
        assertEquals("minis.a.list", visible[0].fullName())
    }

    @Test
    fun `disabled plugin tools are invisible`() {
        val tools = listOf(PluginToolAdapter.PluginTool("minis.a", "list", "列出"))
        val (visible, _) = PluginToolAdapter.visibleTools(tools, emptySet())
        assertTrue(visible.isEmpty())
    }

    @Test
    fun `fromLegacy maps 005-style definitions`() {
        val tool = PluginToolAdapter.fromLegacy(
            pluginId = "minis.a",
            toolName = "app_manager",
            description = "管理应用",
            legacyParams = listOf(Triple("query", "STRING", "搜索词")),
            requiredParams = setOf("query"),
            risk = "WRITE_USER_CONFIRMED",
            permission = "android.permission.QUERY_ALL_PACKAGES",
            requiresUserConsent = true,
        )
        assertEquals("minis.a.app_manager", tool.fullName())
        assertTrue(tool.params[0].required)
        assertTrue(tool.isWellFormed())
    }
}
