package com.openminis.app.debug

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-debugserver-export-no-secrets] provider.export RPC 只导配置骨架：
 * apiKey / bearer 一律不许出 RPC。纯 JSON 变换，可在 JVM 上直接测。
 */
class ProviderDebugMethodsStripTest {

    private fun payload(): JSONObject = JSONObject(
        """{
            "providerType": "openAI", "label": "Test", "credentialType": "apiKey",
            "apiKey": "QUJDREVGR0g=",
            "manualOAuthToken": "TUFOVUFMIQ==",
            "oauthToken": "T0FVVEg=",
            "oauthEmail": "dGVzdEB4LmNvbQ==",
            "oauthGcpProject": "cHJvamVjdA==",
            "customBaseURL": "https://api.example.com",
            "models": [
                {"id": "m1", "overrides": {"customHeaders": {
                    "Authorization": "Bearer live-secret",
                    "x-api-key": "sk-live",
                    "X-Custom-Token": "tok-123",
                    "X-Tenant": "acme"
                }}},
                {"id": "m2"}
            ]
        }""",
    )

    @Test
    fun `credential fields are removed`() {
        val out = ProviderDebugMethods.stripCredentialsForRpc(payload())
        for (key in listOf("apiKey", "manualOAuthToken", "oauthToken", "oauthEmail", "oauthGcpProject")) {
            assertFalse("expected $key to be stripped", out.has(key))
        }
        assertFalse(out.toString().contains("QUJDREVGR0g="))
        assertFalse(out.toString().contains("TUFOVUFMIQ=="))
    }

    @Test
    fun `config skeleton survives`() {
        val out = ProviderDebugMethods.stripCredentialsForRpc(payload())
        assertEquals("openAI", out.getString("providerType"))
        assertEquals("Test", out.getString("label"))
        assertEquals("https://api.example.com", out.getString("customBaseURL"))
        assertEquals(2, out.getJSONArray("models").length())
    }

    @Test
    fun `secret-bearing custom headers are dropped, others kept`() {
        val out = ProviderDebugMethods.stripCredentialsForRpc(payload())
        val headers = out.getJSONArray("models").getJSONObject(0)
            .getJSONObject("overrides").getJSONObject("customHeaders")
        assertFalse(headers.has("Authorization"))
        assertFalse(headers.has("x-api-key"))
        assertFalse(headers.has("X-Custom-Token"))
        assertTrue(headers.has("X-Tenant"))
        assertEquals("acme", headers.getString("X-Tenant"))
        assertFalse(out.toString().contains("live-secret"))
    }

    @Test
    fun `payload without credentials passes through unchanged`() {
        val plain = JSONObject("""{"providerType":"openAI","label":"L","models":[]}""")
        val out = ProviderDebugMethods.stripCredentialsForRpc(plain)
        assertEquals("L", out.getString("label"))
        assertEquals(0, out.getJSONArray("models").length())
    }
}
