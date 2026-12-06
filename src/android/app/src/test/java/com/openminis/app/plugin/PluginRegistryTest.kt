package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginKind
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import com.openminis.app.plugin.PluginDefinition.PluginSource
import com.openminis.app.plugin.PluginDefinition.SemVer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PluginRegistry 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 008 README：
 * `./gradlew :app:testGithubDebugUnitTest --tests 'com.openminis.app.plugin.*'`
 */
class PluginRegistryTest {

    private fun manifest(
        id: String,
        provides: List<String> = emptyList(),
        requires: List<String> = emptyList(),
        enabled: Boolean = true,
    ) = PluginManifest(
        id = PluginId(id),
        name = id,
        version = SemVer(1, 0, 0),
        description = "test plugin $id",
        kind = PluginKind.TOOL,
        source = PluginSource.USER,
        provides = provides,
        requires = requires,
        enabledByDefault = enabled,
    )

    @Test
    fun `register ok returns disposer and plugin is usable`() {
        val registry = PluginRegistry()
        val result = registry.register(manifest("minis.a", provides = listOf("tools.a")))
        assertTrue(result is PluginRegistry.RegisterResult.Ok)
        assertTrue(registry.isUsable(PluginId("minis.a")))
        assertEquals(listOf("tools.a"), registry.visibleServices())
    }

    @Test
    fun `duplicate id is rejected not overwritten`() {
        val registry = PluginRegistry()
        registry.register(manifest("minis.a"))
        val second = registry.register(manifest("minis.a"))
        assertTrue(second is PluginRegistry.RegisterResult.Rejected)
        assertEquals(1, registry.size())
    }

    @Test
    fun `missing dependency is rejected at load not at call time`() {
        val registry = PluginRegistry()
        val result = registry.register(manifest("minis.b", requires = listOf("tools.missing")))
        assertTrue(result is PluginRegistry.RegisterResult.Rejected)
    }

    @Test
    fun `disposer unregisters and second dispose is a no-op`() {
        val registry = PluginRegistry()
        val result = registry.register(manifest("minis.a")) as PluginRegistry.RegisterResult.Ok
        result.disposer.dispose()
        assertFalse(registry.isUsable(PluginId("minis.a")))
        assertEquals(0, registry.size())
        result.disposer.dispose()
        assertEquals(0, registry.size())
    }

    @Test
    fun `disabled plugin is not visible to the model`() {
        val registry = PluginRegistry()
        registry.register(manifest("minis.a", provides = listOf("tools.a")))
        registry.setEnabled(PluginId("minis.a"), false)
        assertTrue(registry.visibleServices().isEmpty())
        assertFalse(registry.isUsable(PluginId("minis.a")))
    }

    @Test
    fun `markFailed quarantines only that plugin`() {
        val registry = PluginRegistry()
        registry.register(manifest("minis.a", provides = listOf("tools.a")))
        registry.register(manifest("minis.b", provides = listOf("tools.b")))
        registry.markFailed(PluginId("minis.a"), "boom")
        assertEquals("boom", registry.failedReason(PluginId("minis.a")))
        assertTrue(registry.isUsable(PluginId("minis.b")))
        assertEquals(listOf("tools.b"), registry.visibleServices())
    }

    @Test
    fun `child scope shares list but unloads only itself`() {
        val registry = PluginRegistry()
        registry.register(manifest("minis.a"))
        val child = registry.childScope("session-1")
        assertEquals(1, child.size())
        child.unregister(PluginId("minis.a"))
        assertEquals(0, child.size())
        assertEquals(1, registry.size())
    }

    @Test
    fun `dumpConfig lists every row by id`() {
        val registry = PluginRegistry()
        registry.register(manifest("minis.a", provides = listOf("tools.a")))
        val lines = registry.dumpConfig()
        assertEquals(1, lines.size)
        assertTrue(lines[0].startsWith("minis.a@1.0.0"))
    }

    @Test
    fun `ill-formed manifest is rejected`() {
        val registry = PluginRegistry()
        val bad = manifest("minis.bad").copy(description = "")
        assertTrue(registry.register(bad) is PluginRegistry.RegisterResult.Rejected)
    }
}
