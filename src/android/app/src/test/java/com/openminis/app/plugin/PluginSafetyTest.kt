package com.openminis.app.plugin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PluginSafety 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。
 */
class PluginSafetyTest {

    @Test
    fun `allowlisted permission passes`() {
        val check = PluginSafety.checkManifest(
            permissions = listOf("android.permission.QUERY_ALL_PACKAGES"),
            risk = "READ_ONLY",
            tools = listOf("app.list"),
        )
        assertTrue(check.canInstall())
        assertTrue(check.warnings.isEmpty())
    }

    @Test
    fun `sensitive permission warns instead of silently passing`() {
        val check = PluginSafety.checkManifest(
            permissions = listOf("android.permission.READ_SMS"),
            risk = "SENSITIVE",
            tools = listOf("sms.read"),
        )
        // READ_SMS 在敏感权限集里：不直接拒绝，但必须在安装时单独说明用途。
        assertTrue(check.warnings.any { it.contains("READ_SMS") })
    }

    @Test
    fun `unknown permission blocks install`() {
        val check = PluginSafety.checkManifest(
            permissions = listOf("android.permission.BIND_DEVICE_ADMIN"),
            risk = "READ_ONLY",
            tools = listOf("x"),
        )
        assertFalse(check.canInstall())
        assertTrue(check.errors.any { it.contains("BIND_DEVICE_ADMIN") })
    }

    @Test
    fun `sensitive risk without any permission warns`() {
        val check = PluginSafety.checkManifest(
            permissions = emptyList(),
            risk = "SENSITIVE",
            tools = listOf("clipboard.read"),
        )
        assertTrue(check.warnings.any { it.contains("偷读") })
    }

    @Test
    fun `isSensitiveAction matches declared actions`() {
        assertTrue(PluginSafety.isSensitiveAction("file.delete"))
        assertTrue(PluginSafety.isSensitiveAction("clipboard.read"))
        assertFalse(PluginSafety.isSensitiveAction("files.scan"))
    }

    // ---- 插件权限边界（2026-12-06 用户定：禁区一票否决） ----

    @Test
    fun `provider secret tool name is vetoed at install`() {
        val check = PluginSafety.checkManifest(
            permissions = emptyList(),
            risk = "READ_ONLY",
            tools = listOf("provider.apiKey.read"),
        )
        assertFalse(check.canInstall())
        assertTrue(check.errors.any { it.contains("一票否决") })
    }

    @Test
    fun `apikey key name in fileAccess is vetoed`() {
        assertTrue(PluginSafety.touchesProviderSecrets(listOf("apikey_1234")))
        assertTrue(PluginSafety.touchesProviderSecrets(listOf("AndroidKeyStore")))
        assertTrue(PluginSafety.touchesProviderSecrets(listOf("Authorization")))
        assertTrue(PluginSafety.touchesProviderSecrets(listOf("provider.billing.read")))
        assertTrue(PluginSafety.touchesProviderSecrets(listOf("oauth.token.read")))
    }

    // ---- 第二批禁区关键词（quota / 会话令牌 / 环境变量 / 设备码 / 提供商实例 / MCP OAuth） ----

    @Test
    fun `second batch forbidden keys are vetoed`() {
        for (value in listOf(
            "quota.read", "quota",
            "session_token", "sessiontoken",
            "id_token", "idtoken",
            "env_var", "envvar",
            "device_code", "devicecode",
            "user_code", "usercode",
            "provider_instance", "providerinstance",
            "mcp_oauth", "mcpoauth",
        )) {
            assertTrue("expected veto: $value", PluginSafety.touchesProviderSecrets(listOf(value)))
        }
    }

    @Test
    fun `second batch keys veto install via checkManifest`() {
        val check = PluginSafety.checkManifest(
            permissions = emptyList(),
            risk = "READ_ONLY",
            tools = listOf("quota.read"),
        )
        assertFalse(check.canInstall())
        assertTrue(check.errors.any { it.contains("一票否决") })
    }

    @Test
    fun `entryFile is checked like any other tool name`() {
        // entryFile 也送进 checkManifest：一个叫 session_token.py 的入口就是禁区。
        val check = PluginSafety.checkManifest(
            permissions = emptyList(),
            risk = "READ_ONLY",
            tools = listOf("scripts/session_token.py"),
        )
        assertFalse(check.canInstall())
    }

    @Test
    fun `token counting tool is not vetoed`() {
        // 裸 `token` 不在禁区关键词里：token 计数类工具不能误伤。
        val check = PluginSafety.checkManifest(
            permissions = emptyList(),
            risk = "READ_ONLY",
            tools = listOf("token.count"),
        )
        assertTrue(check.canInstall())
        assertFalse(PluginSafety.isForbiddenAction("token.count"))
        assertTrue(PluginSafety.isForbiddenAction("provider.apiKey.read"))
        assertTrue(PluginSafety.isForbiddenAction("keystore.read"))
    }

    @Test
    fun `allowed modification scopes cover ui tools flows panels`() {
        assertTrue(PluginSafety.isAllowedScope("ui"))
        assertTrue(PluginSafety.isAllowedScope("panels"))
        assertTrue(PluginSafety.isAllowedScope("tools"))
        assertFalse(PluginSafety.isAllowedScope("provider.apiKey"))
    }

    @Test
    fun `review checklist mentions least privilege and backup`() {
        val list = PluginSafety.reviewChecklist("示例插件")
        assertTrue(list.any { it.contains("最少") })
        assertTrue(list.any { it.contains("备份") })
        assertTrue(list.any { it.contains("示例插件") })
    }
}
