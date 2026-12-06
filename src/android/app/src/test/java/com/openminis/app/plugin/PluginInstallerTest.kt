package com.openminis.app.plugin

import com.openminis.app.plugin.PluginInstaller.InstallRequest
import com.openminis.app.plugin.PluginInstaller.InstallResult
import com.openminis.app.plugin.PluginInstaller.InstallSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PluginInstaller 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架、无 IO、无网络。
 */
class PluginInstallerTest {

    private val runtimes = mapOf("python3" to "3.12", "node" to "22", "bash" to "5.2")

    private fun json(
        id: String = "minis.example.x",
        runtime: String = "none",
        entryFile: String? = null,
        entry: String = "skill",
        permissions: String = "",
        risk: String = "READ_ONLY",
        version: String = "1.0.0",
        requires: String = "",
        tools: String = "",
    ): String {
        val entryPart = if (entryFile != null) ",\"entryFile\":\"$entryFile\"" else ""
        return """{"id":"$id","name":"X","version":"$version","author":"A","description":"d","entry":"$entry","tools":[$tools],"provides":[],"requires":[$requires],"permissions":[$permissions],"risk":"$risk","schemaVersion":1,"kind":"tool","runtime":"$runtime","timeoutMs":30000,"needsNetwork":false,"fileAccess":[]$entryPart}"""
    }

    private fun request(
        manifestJson: String,
        entries: List<String> = listOf("manifest.json", "SKILL.md"),
        expectedSha: String? = null,
        actualSha: String? = null,
        confirmed: Boolean = true,
        availableRuntimes: Map<String, String> = runtimes,
    ) = InstallRequest(
        source = InstallSource.LOCAL_FILE,
        location = "/tmp/x.zip",
        entryNames = entries,
        manifestJson = manifestJson,
        expectedSha256 = expectedSha,
        actualSha256 = actualSha,
        userConfirmedPermissions = confirmed,
        availableRuntimes = availableRuntimes,
    )

    @Test
    fun `install succeeds and new plugin starts disabled`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(request(json()), registry)
        assertTrue(result is InstallResult.Success)
        assertFalse(registry.isUsable(PluginDefinition.PluginId("minis.example.x")))
        assertEquals(1, registry.size())
    }

    @Test
    fun `hash mismatch fails at VERIFY_HASH and installs nothing`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(json(), expectedSha = "aaa", actualSha = "bbb"), registry,
        )
        assertTrue(result is InstallResult.Failed)
        assertEquals(PluginInstaller.InstallStage.VERIFY_HASH, (result as InstallResult.Failed).stage)
        assertEquals(0, registry.size())
    }

    @Test
    fun `http url is rejected`() {
        val registry = PluginRegistry()
        val req = request(json()).copy(source = InstallSource.URL, location = "http://example.com/x.zip")
        val result = PluginInstaller.install(req, registry)
        assertTrue(result is InstallResult.Failed)
        assertEquals(0, registry.size())
    }

    @Test
    fun `https url is accepted`() {
        val registry = PluginRegistry()
        val req = request(json()).copy(source = InstallSource.URL, location = "https://example.com/x.zip")
        assertTrue(PluginInstaller.install(req, registry) is InstallResult.Success)
    }

    @Test
    fun `permissioned plugin without confirmation returns NeedsPermissionReview`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(json(permissions = "\"android.permission.QUERY_ALL_PACKAGES\""), confirmed = false),
            registry,
        )
        assertTrue(result is InstallResult.NeedsPermissionReview)
        assertEquals(0, registry.size())
        val confirmed = PluginInstaller.install(
            request(json(permissions = "\"android.permission.QUERY_ALL_PACKAGES\""), confirmed = true),
            registry,
        )
        assertTrue(confirmed is InstallResult.Success)
    }

    @Test
    fun `missing runtime fails with a clear message`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(
                json(runtime = "python3", entryFile = "scripts/main.py", entry = "script"),
                entries = listOf("manifest.json", "SKILL.md", "scripts/main.py"),
                availableRuntimes = mapOf("node" to "22"),
            ),
            registry,
        )
        assertTrue(result is InstallResult.Failed)
        val reason = (result as InstallResult.Failed).reason
        assertTrue(reason.contains("python3"))
        assertEquals(0, registry.size())
    }

    @Test
    fun `entry runtime mismatch fails`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(
                json(runtime = "node", entryFile = "scripts/main.py", entry = "script"),
                entries = listOf("manifest.json", "SKILL.md", "scripts/main.py"),
            ),
            registry,
        )
        assertTrue(result is InstallResult.Failed)
    }

    @Test
    fun `update replaces old version and reports it`() {
        val registry = PluginRegistry()
        PluginInstaller.install(request(json(version = "1.0.0")), registry)
        val result = PluginInstaller.install(request(json(version = "1.1.0")), registry)
        val success = result as InstallResult.Success
        assertTrue(success.isUpdate)
        assertEquals("1.0.0", success.replacedVersion.toString())
        assertEquals(1, registry.size())
    }

    @Test
    fun `missing plugin dependency fails`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(json(requires = "\"plugin:minis.missing\"")),
            registry,
        )
        assertTrue(result is InstallResult.Failed)
        assertEquals(PluginInstaller.InstallStage.CHECK_DEPENDENCIES, (result as InstallResult.Failed).stage)
    }

    @Test
    fun `uninstall removes from registry`() {
        val registry = PluginRegistry()
        PluginInstaller.install(request(json()), registry)
        assertTrue(PluginInstaller.uninstall("minis.example.x", registry))
        assertFalse(PluginInstaller.uninstall("minis.example.x", registry))
    }

    @Test
    fun `hasUpdate only when candidate is newer`() {
        assertTrue(PluginInstaller.hasUpdate(PluginDefinition.SemVer(1, 0, 0), PluginDefinition.SemVer(1, 0, 1)))
        assertFalse(PluginInstaller.hasUpdate(PluginDefinition.SemVer(1, 0, 1), PluginDefinition.SemVer(1, 0, 1)))
        assertFalse(PluginInstaller.hasUpdate(PluginDefinition.SemVer(2, 0, 0), PluginDefinition.SemVer(1, 9, 9)))
    }

    // ---- 插件权限边界（2026-12-06 用户定：安装时一票否决） ----

    @Test
    fun `plugin touching provider secrets is vetoed at install`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(json(tools = "\"provider.apiKey.read\"")),
            registry,
        )
        assertTrue(result is InstallResult.Failed)
        assertEquals(PluginInstaller.InstallStage.PERMISSION_REVIEW, (result as InstallResult.Failed).stage)
        assertTrue(result.reason.contains("一票否决"))
        assertEquals(0, registry.size())
    }

    @Test
    fun `plugin with unknown permission is vetoed at install`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(json(permissions = "\"android.permission.BIND_DEVICE_ADMIN\"")),
            registry,
        )
        assertTrue(result is InstallResult.Failed)
        assertEquals(0, registry.size())
    }

    // ---- 插件 id / 入口文件校验 ----

    @Test
    fun `malformed plugin id fails at PARSE_MANIFEST and installs nothing`() {
        for (badId in listOf("../evil", "Bad Id", "UPPER", "minis/x")) {
            val registry = PluginRegistry()
            val result = PluginInstaller.install(request(json(id = badId)), registry)
            assertTrue("expected Failed for id: $badId", result is InstallResult.Failed)
            assertEquals(PluginInstaller.InstallStage.PARSE_MANIFEST, (result as InstallResult.Failed).stage)
            assertEquals(0, registry.size())
        }
    }

    @Test
    fun `entryFile must be a relative path inside the package`() {
        // 绝对路径。
        run {
            val registry = PluginRegistry()
            val result = PluginInstaller.install(
                request(
                    json(runtime = "python3", entryFile = "/etc/passwd", entry = "script"),
                    entries = listOf("manifest.json", "SKILL.md", "/etc/passwd"),
                ),
                registry,
            )
            assertTrue(result is InstallResult.Failed)
            assertEquals(0, registry.size())
        }
        // 目录穿越。
        run {
            val registry = PluginRegistry()
            val result = PluginInstaller.install(
                request(
                    json(runtime = "python3", entryFile = "../evil.py", entry = "script"),
                    entries = listOf("manifest.json", "SKILL.md", "../evil.py"),
                ),
                registry,
            )
            assertTrue(result is InstallResult.Failed)
            assertEquals(0, registry.size())
        }
        // 声明了入口，但包里没有这个文件。
        run {
            val registry = PluginRegistry()
            val result = PluginInstaller.install(
                request(
                    json(runtime = "python3", entryFile = "scripts/main.py", entry = "script"),
                    entries = listOf("manifest.json", "SKILL.md"),
                ),
                registry,
            )
            assertTrue(result is InstallResult.Failed)
            assertEquals(PluginInstaller.InstallStage.VALIDATE_PACKAGE, (result as InstallResult.Failed).stage)
            assertEquals(0, registry.size())
        }
    }

    @Test
    fun `entryFile present in package installs fine`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(
                json(runtime = "python3", entryFile = "scripts/main.py", entry = "script"),
                entries = listOf("manifest.json", "SKILL.md", "scripts/main.py"),
            ),
            registry,
        )
        assertTrue(result is InstallResult.Success)
    }

    @Test
    fun `malformed plugin dependency id fails instead of crashing`() {
        val registry = PluginRegistry()
        val result = PluginInstaller.install(
            request(json(requires = "\"plugin:Bad Id\"")),
            registry,
        )
        assertTrue(result is InstallResult.Failed)
        assertEquals(0, registry.size())
    }
}
