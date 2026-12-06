package com.openminis.app.mcp.oauth

import android.content.Context
import com.openminis.app.data.repository.MCPRepository
import com.openminis.app.logging.AppLogger
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * [H3] MCP 令牌宿主代理：沙箱里的插件再也读不到 MCP OAuth token 明文。
 *
 * 之前的问题：[MCPOAuthController.materializeBridge] 把 access_token /
 * refresh_token / client_secret 明文写进
 * `minis-global/mcp-servers/oauth/<server>.json`，而整个 `mcp-servers`
 * 目录是 bind-mount 进沙箱的（SessionMounts.GLOBAL_SUBDIRS）——沙箱里
 * 跑的任何插件脚本、任何 shell 命令都能 `cat` 走长期有效的
 * refresh_token 和 client_secret。令牌本身存在 EncryptedSharedPreferences
 * （[MCPOAuthStore]）里是对的，漏在挂载目录下的明文桥接文件是错的。
 *
 * 新的规则：
 * - 桥接文件只剩非敏感元数据（token_endpoint / client_id / resource /
 *   expires_at + broker 标记），一个 token 字符都没有；
 * - 沙箱里的 minis-mcp-cli 需要调 OAuth 的 MCP 服务器时，不再读文件，
 *   而是问宿主：POST http://127.0.0.1:54547/token {"server": "<id>"}。
 *   proot 与宿主共享网络命名空间，127.0.0.1 在沙箱里就是宿主自己
 *   （见 NetworkShellEnvironment 的注释），所以这条路不用新开端口映射；
 * - 宿主只发当前有效的 access_token（过期了宿主自己先 refresh，
 *   见 [StoreMcpTokenSource]），refresh_token 和 client_secret
 *   永远不出宿主内存；每次发 token 只记服务器名 + 结果，不记 token 内容；
 * - 桥接文件由旧版留下的明文 token，启动时一次性洗掉
 *   （[scrubLegacyBridgeFiles]，只留元数据）。
 *
 * 诚实说明：同一个沙箱里的任何进程都能连 127.0.0.1，所以代理挡不住
 * “正在运行的插件在同一时刻向代理要一个 access_token”——它挡的是
 * 持久化泄露（refresh_token / client_secret 被读走后长期可用、被导
 * 出、被备份走）。access_token 短期有效、宿主可随时吊销（signOut 即
 * 失效），且每一次发放都有日志。真要做到插件连 access_token 都拿不到，
 * 得把 MCP 调用整个搬到宿主进程里做，那是另一个量级的工作，不在本项。
 */
object McpTokenBroker {

    private const val TAG = "McpTokenBroker"

    /** 固定环回端口，挨着 OAuthCallbackServer 的 54546。 */
    const val BROKER_PORT = 54547

    const val PATH_TOKEN = "/token"

    /** 令牌来源：宿主侧读加密存储，过期了自己 refresh。 */
    fun interface TokenSource {
        suspend fun accessToken(server: String): TokenResult
    }

    sealed class TokenResult {
        /** 当前有效的 access_token；[expiresAtSec] 是 Unix 秒，0 = 未给过期时间。 */
        data class Fresh(val accessToken: String, val expiresAtSec: Long) : TokenResult()

        /** 没授权 / 授权已被吊销 / 服务器不存在（对外不区分，避免探查）。 */
        object NeedsSignIn : TokenResult()

        /** 授权还在，但这次续不上（离线、服务端拒绝以外的失败）。 */
        object Unavailable : TokenResult()
    }

    /**
     * 生产用的令牌来源：加密存储（[MCPOAuthStore]，经 [McpOAuthSecrets]）
     * + 宿主的 refresh（[MCPOAuthController.freshness]）。服务器的
     * OAuth 配置（client id / endpoints）读 servers.json（非敏感）。
     */
    class StoreMcpTokenSource(context: Context) : TokenSource {
        private val appContext = context.applicationContext
        private val secrets: McpOAuthSecrets = StoreMcpOAuthSecrets(appContext)
        private val repository by lazy { MCPRepository(appContext) }
        private val controller by lazy { MCPOAuthController(appContext) }

        override suspend fun accessToken(server: String): TokenResult {
            val config = repository.servers.value.firstOrNull { it.id == server }
                ?: return TokenResult.NeedsSignIn
            val oauth = config.oauth ?: return TokenResult.NeedsSignIn
            val tokens = secrets.tokens(server) ?: return TokenResult.NeedsSignIn
            if (tokens.expiresAtMs <= 0 ||
                System.currentTimeMillis() <= tokens.expiresAtMs - 60_000
            ) {
                return TokenResult.Fresh(tokens.accessToken, tokens.expiresAtMs / 1000)
            }
            return when (controller.freshness(server, oauth, config.url)) {
                MCPOAuthController.Freshness.FRESH,
                MCPOAuthController.Freshness.RENEWED -> {
                    val fresh = secrets.tokens(server) ?: return TokenResult.NeedsSignIn
                    TokenResult.Fresh(fresh.accessToken, fresh.expiresAtMs / 1000)
                }
                MCPOAuthController.Freshness.NEEDS_SIGN_IN -> TokenResult.NeedsSignIn
                MCPOAuthController.Freshness.UNKNOWN -> TokenResult.Unavailable
            }
        }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    /** 宿主启动时调一次（IO 线程）：起代理 + 洗旧桥接文件。失败只记日志，MCP OAuth 走失败关闭（guest 侧报 AUTH_REQUIRED）。 */
    @Synchronized
    fun start(context: Context): Boolean {
        if (serverSocket != null) return true
        val ok = startInternal(BROKER_PORT, StoreMcpTokenSource(context))
        if (ok) {
            // 旧版留下的明文桥接文件：洗掉 token，只留元数据。放后台做，
            // 不挡启动；洗完 guest 下次调 MCP 就走代理了。
            val bridgeDir = MCPOAuthController.defaultBridgeDir(context)
            Thread({
                runCatching {
                    val scrubbed = scrubLegacyBridgeFiles(bridgeDir)
                    if (scrubbed > 0) {
                        AppLogger.info(TAG, "[Broker] scrubbed $scrubbed legacy bridge file(s) in ${bridgeDir.path}")
                    }
                }.onFailure {
                    AppLogger.warning(TAG, "[Broker] scrub failed: ${it.message}")
                }
            }, "McpTokenBroker-scrub").apply { isDaemon = true }.start()
        }
        return ok
    }

    /** 测试用：指定端口与假来源。port = 0 时由系统分配，看 [localPort]。 */
    @Synchronized
    internal fun startForTest(port: Int, source: TokenSource): Boolean =
        startInternal(port, source)

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }.onFailure { }
        serverSocket = null
        acceptThread = null
    }

    fun isRunning(): Boolean = serverSocket != null

    fun localPort(): Int = serverSocket?.localPort ?: -1

    private fun startInternal(port: Int, source: TokenSource): Boolean {
        if (serverSocket != null) return true
        val socket = try {
            ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
        } catch (e: Exception) {
            AppLogger.warning(TAG, "[Broker] could not listen on 127.0.0.1:$port: ${e.message}")
            return false
        }
        serverSocket = socket
        val thread = Thread({
            while (!socket.isClosed) {
                val conn = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                Thread({ handleConnection(conn, source) }, "McpTokenBroker-conn")
                    .apply { isDaemon = true }.start()
            }
        }, "McpTokenBroker-accept").apply { isDaemon = true }
        acceptThread = thread
        thread.start()
        AppLogger.info(TAG, "[Broker] listening on 127.0.0.1:${socket.localPort}")
        return true
    }

    private fun handleConnection(socket: Socket, source: TokenSource) {
        socket.use { s ->
            try {
                s.soTimeout = 10_000
                val input = s.getInputStream()
                val requestLine = readLine(input) ?: return
                val parts = requestLine.trim().split(" ")
                if (parts.size < 2) {
                    respond(s, 400, errorJson("bad_request"))
                    return
                }
                val (method, path) = parts[0] to parts[1]
                var contentLength = 0
                while (true) {
                    val line = readLine(input) ?: return
                    if (line.isBlank()) break
                    val idx = line.indexOf(':')
                    if (idx > 0 &&
                        line.substring(0, idx).trim().equals("Content-Length", ignoreCase = true)
                    ) {
                        contentLength = line.substring(idx + 1).trim().toIntOrNull() ?: 0
                    }
                }
                if (method != "POST" || path != PATH_TOKEN) {
                    respond(s, 404, errorJson("not_found"))
                    return
                }
                if (contentLength <= 0 || contentLength > 4096) {
                    respond(s, 400, errorJson("bad_request"))
                    return
                }
                val body = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(body, read, contentLength - read)
                    if (n < 0) break
                    read += n
                }
                val server = runCatching {
                    JSONObject(String(body, 0, read, Charsets.UTF_8)).optString("server", "")
                }.getOrDefault("")
                if (!MCPOAuthController.isBridgeSafeName(server)) {
                    respond(s, 400, errorJson("bad_request"))
                    return
                }
                val result = runBlocking { source.accessToken(server) }
                when (result) {
                    is TokenResult.Fresh -> {
                        // 只记服务器名 + 结果，不记 token 内容（也不记长度）。
                        AppLogger.info(TAG, "[Broker] token for '$server': fresh")
                        respond(
                            s, 200,
                            JSONObject()
                                .put("access_token", result.accessToken)
                                .put("expires_at", result.expiresAtSec),
                        )
                    }
                    TokenResult.NeedsSignIn -> {
                        AppLogger.info(TAG, "[Broker] token for '$server': needs sign-in")
                        respond(s, 401, errorJson("needs_sign_in"))
                    }
                    TokenResult.Unavailable -> {
                        AppLogger.info(TAG, "[Broker] token for '$server': unavailable")
                        respond(s, 503, errorJson("unavailable"))
                    }
                }
            } catch (_: SocketTimeoutException) {
                // 慢连接直接丢掉，不记日志（沙箱里重试会再来）。
            } catch (e: Exception) {
                AppLogger.warning(TAG, "[Broker] connection failed: ${e.message}")
            }
        }
    }

    private fun errorJson(error: String): JSONObject = JSONObject().put("error", error)

    private fun respond(socket: Socket, status: Int, body: JSONObject) {
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status ${reason(status)}\r\n" +
            "Content-Type: application/json\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        503 -> "Service Unavailable"
        else -> "Error"
    }

    /** 从原始流读一行（\n 结尾，不含换行符），null = 流已关。 */
    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString(Charsets.UTF_8)
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
            if (out.size() > 8192) return null
        }
        return out.toString(Charsets.UTF_8)
    }

    // -- 旧桥接文件清洗 --

    /**
     * 洗一个桥接文件：删掉 access_token / refresh_token / client_secret，
     * 只留非敏感元数据（token_endpoint / client_id / resource / expires_at），
     * 再打上 broker 标记。文件损坏到读不出 JSON 时直接删掉（宿主下次
     * 签名/刷新时会重写元数据）。返回 true = 文件被改过或删掉了。
     */
    fun scrubBridgeFile(file: File): Boolean {
        val obj = runCatching { JSONObject(file.readText()) }.getOrNull()
            ?: run {
                file.delete()
                return true
            }
        if (!obj.has("access_token") && !obj.has("refresh_token") && !obj.has("client_secret")) {
            return false
        }
        obj.remove("access_token")
        obj.remove("refresh_token")
        obj.remove("client_secret")
        obj.put("broker", true)
        obj.put("broker_port", BROKER_PORT)
        return runCatching {
            file.writeText(obj.toString())
            true
        }.getOrDefault(false)
    }

    /** 洗掉桥接目录下所有含明文 token 的文件；返回被改过的文件数。 */
    fun scrubLegacyBridgeFiles(bridgeDir: File): Int {
        if (!bridgeDir.isDirectory) return 0
        var scrubbed = 0
        bridgeDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".json") && scrubBridgeFile(f)) scrubbed++
        }
        return scrubbed
    }
}
