package com.openminis.app.mcp.oauth

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * [H3] MCP 令牌宿主代理的 JVM 单元测试。纯 JVM（ServerSocket +
 * HttpURLConnection），不用 Robolectric：代理本身不碰 Android 框架，
 * 令牌来源由测试替身提供。
 */
class McpTokenBrokerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val freshSource = McpTokenBroker.TokenSource { server ->
        when (server) {
            "srv" -> McpTokenBroker.TokenResult.Fresh("access-1", 1_789_999_999L)
            "down" -> McpTokenBroker.TokenResult.Unavailable
            else -> McpTokenBroker.TokenResult.NeedsSignIn
        }
    }

    @Before
    fun setUp() {
        McpTokenBroker.stop()
    }

    @After
    fun tearDown() {
        McpTokenBroker.stop()
    }

    private fun post(port: Int, path: String, body: String, method: String = "POST"): Pair<Int, String> {
        val conn = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        if (method == "POST") {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val text = runCatching {
            (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
        }.getOrDefault("")
        conn.disconnect()
        return code to text
    }

    @Test
    fun `broker serves a fresh access token and nothing else`() {
        assertTrue(McpTokenBroker.startForTest(0, freshSource))
        val port = McpTokenBroker.localPort()
        assertTrue(port > 0)
        val (code, text) = post(port, "/token", """{"server":"srv"}""")
        assertEquals(200, code)
        val obj = JSONObject(text)
        assertEquals("access-1", obj.getString("access_token"))
        assertEquals(1_789_999_999L, obj.getLong("expires_at"))
        // 响应里只有 access_token + expires_at，没有 refresh_token / client_secret。
        assertFalse(obj.has("refresh_token"))
        assertFalse(obj.has("client_secret"))
    }

    @Test
    fun `unknown server is needs-sign-in, not a leak`() {
        assertTrue(McpTokenBroker.startForTest(0, freshSource))
        val (code, text) = post(McpTokenBroker.localPort(), "/token", """{"server":"nope"}""")
        assertEquals(401, code)
        assertEquals("needs_sign_in", JSONObject(text).getString("error"))
    }

    @Test
    fun `unavailable refresh is 503`() {
        assertTrue(McpTokenBroker.startForTest(0, freshSource))
        val (code, text) = post(McpTokenBroker.localPort(), "/token", """{"server":"down"}""")
        assertEquals(503, code)
        assertEquals("unavailable", JSONObject(text).getString("error"))
    }

    @Test
    fun `unsafe server names are refused`() {
        assertTrue(McpTokenBroker.startForTest(0, freshSource))
        val (code, _) = post(McpTokenBroker.localPort(), "/token", """{"server":"../evil"}""")
        assertEquals(400, code)
    }

    @Test
    fun `wrong method or path is 404`() {
        assertTrue(McpTokenBroker.startForTest(0, freshSource))
        val port = McpTokenBroker.localPort()
        assertEquals(404, post(port, "/other", """{"server":"srv"}""").first)
        assertEquals(404, post(port, "/token", "", method = "GET").first)
    }

    @Test
    fun `token source is suspendable - broker waits for the refresh`() {
        val slowSource = McpTokenBroker.TokenSource { _ ->
            runBlocking {
                kotlinx.coroutines.delay(50)
                McpTokenBroker.TokenResult.Fresh("slow-1", 0L)
            }
        }
        assertTrue(McpTokenBroker.startForTest(0, slowSource))
        val (code, text) = post(McpTokenBroker.localPort(), "/token", """{"server":"srv"}""")
        assertEquals(200, code)
        assertEquals("slow-1", JSONObject(text).getString("access_token"))
    }

    // -- 旧桥接文件清洗 --

    @Test
    fun `scrub removes plaintext tokens but keeps metadata`() {
        val dir = tmp.newFolder("oauth")
        val file = File(dir, "srv.json")
        file.writeText(
            """{"access_token":"a","refresh_token":"r","client_secret":"s",
                "token_endpoint":"https://x/token","client_id":"c1",
                "resource":"https://x/mcp","expires_at":1789999999}""",
        )
        assertTrue(McpTokenBroker.scrubBridgeFile(file))
        val obj = JSONObject(file.readText())
        assertFalse(obj.has("access_token"))
        assertFalse(obj.has("refresh_token"))
        assertFalse(obj.has("client_secret"))
        assertEquals("https://x/token", obj.getString("token_endpoint"))
        assertEquals("c1", obj.getString("client_id"))
        assertEquals("https://x/mcp", obj.getString("resource"))
        assertTrue(obj.optBoolean("broker", false))
        assertEquals(McpTokenBroker.BROKER_PORT, obj.getInt("broker_port"))
    }

    @Test
    fun `scrub leaves a metadata-only bridge alone`() {
        val dir = tmp.newFolder("oauth")
        val file = File(dir, "srv.json")
        file.writeText(
            """{"token_endpoint":"https://x/token","client_id":"c1","broker":true}""",
        )
        assertFalse(McpTokenBroker.scrubBridgeFile(file))
        assertEquals(
            """{"token_endpoint":"https://x/token","client_id":"c1","broker":true}""",
            file.readText(),
        )
    }

    @Test
    fun `scrub deletes a corrupt bridge file`() {
        val dir = tmp.newFolder("oauth")
        val file = File(dir, "srv.json")
        file.writeText("{not json")
        assertTrue(McpTokenBroker.scrubBridgeFile(file))
        assertFalse(file.exists())
    }

    @Test
    fun `scrubLegacyBridgeFiles counts only files it changed`() {
        val dir = tmp.newFolder("oauth")
        File(dir, "a.json").writeText("""{"access_token":"a"}""")
        File(dir, "b.json").writeText("""{"broker":true}""")
        File(dir, "c.txt").writeText("""{"access_token":"a"}""")
        assertEquals(1, McpTokenBroker.scrubLegacyBridgeFiles(dir))
        assertFalse(JSONObject(File(dir, "a.json").readText()).has("access_token"))
    }
}
