package com.openminis.app.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [T-android-oauth-log-redaction] sanitizeBody masks credential values and truncates. */
class OAuthLogRedactionTest {

    @Test
    fun `credential field values are masked`() {
        val body = """{"access_token":"sk-live-SECRET","refresh_token":"rt-SECRET2","token_type":"bearer"}"""
        val out = OAuthManager.sanitizeBody(body)
        assertFalse(out.contains("sk-live-SECRET"))
        assertFalse(out.contains("rt-SECRET2"))
        // Masked by length (OAuthLogRedaction.jsonBody format), not by "***".
        assertTrue(out.contains("\"access_token\":\"<len=14>\""))
        assertTrue(out.contains("\"refresh_token\":\"<len=10>\""))
        // Non-sensitive fields survive for diagnostics.
        assertTrue(out.contains("token_type"))
    }

    @Test
    fun `device_code and key variants are masked`() {
        val body = """{"device_code":"dc-SECRET","key":"or-KEY","client_secret":"cs-SECRET"}"""
        val out = OAuthManager.sanitizeBody(body)
        assertFalse(out.contains("dc-SECRET"))
        assertFalse(out.contains("or-KEY"))
        assertFalse(out.contains("cs-SECRET"))
    }

    @Test
    fun `plain error body passes through and long body truncates`() {
        assertEquals("""{"error":"invalid_grant"}""", OAuthManager.sanitizeBody("""{"error":"invalid_grant"}"""))
        val long = "x".repeat(1000)
        val out = OAuthManager.sanitizeBody(long)
        assertTrue(out.length < 340)
        assertTrue(out.endsWith("…(1000 chars)"))
    }

    @Test
    fun `form-encoded secret params are masked`() {
        val body = "grant_type=authorization_code&code=SECRETCODE123&client_secret=SECRET2&redirect_uri=https://example.com/cb"
        val out = OAuthManager.sanitizeBody(body)
        assertFalse(out.contains("SECRETCODE123"))
        assertFalse(out.contains("SECRET2"))
        assertTrue(out.contains("code=<len=13>"))
        assertTrue(out.contains("client_secret=<len=7>"))
        // Non-secret params survive.
        assertTrue(out.contains("grant_type=authorization_code"))
        assertTrue(out.contains("redirect_uri=https://example.com/cb"))
    }

    @Test
    fun `jsonBody masks device_code and user_code`() {
        val out = OAuthLogRedaction.jsonBody("""{"device_code":"dc-SECRET","user_code":"USER-CODE-1"}""")
        assertFalse(out.contains("dc-SECRET"))
        assertFalse(out.contains("USER-CODE-1"))
        assertTrue(out.contains("\"device_code\":\"<len=9>\""))
        assertTrue(out.contains("\"user_code\":\"<len=11>\""))
    }

    @Test
    fun `formBody masks api_key but not api_key_suffix lookalikes`() {
        val out = OAuthLogRedaction.formBody("api_key=REALKEY&api_key_suffix=public&key=K2")
        assertFalse(out.contains("REALKEY"))
        assertTrue(out.contains("api_key=<len=7>"))
        assertTrue(out.contains("api_key_suffix=public"))
        assertTrue(out.contains("key=<len=2>"))
    }
}
