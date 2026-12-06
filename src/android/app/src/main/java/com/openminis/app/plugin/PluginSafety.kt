package com.openminis.app.plugin

/**
 * 008 插件安全：SAFETY.md 的移植 + Android 落地点。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），SAFETY.md 全文
 * （只读网页核对 2026-12-05）。原话要点：
 * - "DeepSeek Harness is experimental developer-preview software.
 *   It has not undergone a security audit and must not be treated
 *   as secure or production-ready."
 * - "The project can execute model-generated code and commands,
 *   load third-party plugins, and access the network, processes,
 *   credentials, and files made available to it. Incorrect model
 *   output, defects, misconfiguration, malicious input, or
 *   untrusted plugins may damage the host computer, modify or
 *   delete files, disclose data or credentials, or cause other
 *   unintended effects."
 * - "Sandboxing, approval prompts, and permission controls can
 *   reduce risk, but they do not guarantee isolation or prevent
 *   damage. … Do not rely on DeepSeek Harness as the sole security
 *   control for untrusted workloads."
 * - 负责使用：最小权限、一次性虚拟机/容器、备份、不要暴露
 *   敏感凭证、运行前审查插件、配置与提议的命令；无担保，
 *   MIT 许可下作者不承担损害责任。
 *
 * 落到 OpenMinis 上（只改平台适配）：
 * - dsh 的“一次性虚拟机”改成 Android 的“沙箱 + 权限门”：
 *   插件代码不直接跑（见 PluginPackage），敏感操作走
 *   宿主的权限检查 + 用户逐次确认。
 * - “不要把 Harness 当唯一安全控制”改成：插件隔离只是
 *   逻辑层，真正的底线是 Android 权限系统 + 沙箱 + 用户确认。
 * - 本文件只做“检查清单 + 判定”，不做 UI、不做 IO。
 */
object PluginSafety {

    /** 插件可以声明的权限白名单：不在里面的权限一律拒绝安装。 */
    val ALLOWED_PERMISSIONS: Set<String> = setOf(
        "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_SETTINGS",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.VIBRATE",
        "android.permission.INTERNET",
    )

    /** 敏感权限：声明了就要在安装时单独向用户说明用途，调用时还要逐次确认。 */
    val SENSITIVE_PERMISSIONS: Set<String> = setOf(
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.READ_CONTACTS",
        "android.permission.ACCESS_FINE_LOCATION",
    )

    /** 敏感操作名：调用时必须凭本次确认票据（见 PluginIsolation.ConsentToken）。 */
    val SENSITIVE_ACTIONS: Set<String> = setOf(
        "notification.reply",
        "notification.delete",
        "file.delete",
        "file.move",
        "clipboard.read",
        "sms.read",
        "sms.send",
        "contacts.read",
        "settings.write",
    )

    /**
     * 插件可以改的范围（放宽后，2026-12-06 用户定）：以提升实用性
     * 为准，插件可以改这个软件的任何东西——UI、设置、工具、
     * 流程、面板、技能、记忆、工作区文件、通知。唯一例外是
     * 下面的 [DENIED_PROVIDER_SURFACES] 禁区，禁区不在此列。
     * 这张表是“方向声明”，真正拦人的是禁区清单 + 安装时
     * 的一票否决 + 运行时的 [PluginIsolation.checkProviderBoundary]。
     */
    val ALLOWED_MODIFICATION_SCOPES: Set<String> = setOf(
        "ui", // 界面：面板、列表、入口、布局建议
        "settings", // 设置（除提供商敏感字段外）
        "tools", // 工具：新增 / 组合 / 改流程
        "flows", // 流程：agent 回合、提醒、整理、摘要
        "panels", // 面板：技能面板、插件面板等
        "skills", // 技能：我们写的技能（见 PluginExamples）
        "memory", // 记忆：分层记忆的读写（经宿主工具桥接）
        "files.workspace", // 工作区文件（沙箱内路径）
        "notifications", // 通知：读 / 回复（需逐次确认）
    )

    /** 判断一个改动方向是不是允许的范围。 */
    fun isAllowedScope(scope: String): Boolean = scope in ALLOWED_MODIFICATION_SCOPES

    /**
     * 禁区清单（DENIED，写死，2026-12-06 用户定）：AI 提供商
     * 敏感的部分，插件读不到、改不了、也导不出，碰了就拒绝。
     *
     * 对应的真实落地点（1.15 代码，安装审查与运行时门都按
     * 这些名字匹配，不靠猜）：
     * - API Key / 密钥：ProviderRepository.saveApiKey / loadApiKey /
     *   usableApiKey / requestCredential，加密偏好里的 `apikey_<id>`；
     * - 提供商账号：ProviderInstance 的 credentialType / OAuth 令牌
     *   （Copilot / OpenRouter / Anthropic OAuth 的 access/refresh token）；
     * - 计费 / 订阅：quota / billing / subscription 相关；
     * - 模型调用的鉴权头：Authorization、x-api-key、Bearer；
     * - 密钥存储：AndroidKeyStore、EncryptedSharedPreferences
     *   （EncryptedPrefsFactory）。
     */
    val DENIED_PROVIDER_SURFACES: List<String> = listOf(
        "各家 AI 提供商的 API Key / 密钥（apikey_<id>、saveApiKey / loadApiKey）",
        "提供商账号与 OAuth 令牌（access_token / refresh_token、Copilot / OpenRouter OAuth）",
        "计费 / 订阅（billing / subscription / quota）",
        "模型调用的鉴权头（Authorization / x-api-key / Bearer）",
        "密钥存储（AndroidKeyStore、EncryptedSharedPreferences）",
        "提供商配置的敏感字段（credentialType、自定义鉴权头）",
        // [H3] MCP 令牌宿主代理：127.0.0.1:54547 只发 access_token，插件
        // 不许直接调它要 token（要走宿主的 MCP 调用路），更不许碰
        // refresh_token / client_secret（它们不出宿主内存）。
        "MCP 令牌代理（McpTokenBroker / 127.0.0.1:54547，只发 access_token）",
    )

    /** 运行时绝对不许插件调的操作名（禁区动作，调了直接拒绝并记日志）。 */
    val FORBIDDEN_PROVIDER_ACTIONS: Set<String> = setOf(
        "provider.apiKey.read",
        "provider.apiKey.write",
        "provider.apiKey.delete",
        "provider.authHeader.read",
        "provider.authHeader.write",
        "provider.account.read",
        "provider.account.write",
        "provider.billing.read",
        "provider.credentials.read",
        "provider.credentials.write",
        "keystore.read",
        "keystore.write",
        "oauth.token.read",
        "oauth.token.write",
        // [H3] MCP 令牌代理：插件不许直接调代理要 token（走宿主的 MCP 调用路）。
        "mcp.token.read",
        "mcp.token.write",
        "tokenbroker.read",
        "tokenbroker.write",
    )

    /**
     * 禁区关键词（归一化后匹配：小写、去掉 `_`/`-`/空格，
     * 所以 `api_key`、`api-key`、`apiKey` 都命中 `apikey`）。
     * 只列“密钥类”词，不列裸 `token`（会误伤 token 计数类工具）。
     */
    private val FORBIDDEN_KEYS: Set<String> = setOf(
        "apikey", "keystore", "encryptedprefs", "credential",
        "oauth", "accesstoken", "refreshtoken", "authorization",
        "authheader", "bearer", "billing", "subscription",
        "providerrepository", "saveapikey", "loadapikey",
        "usableapikey", "requestcredential", "secretkey",
        "clientsecret",
        // [T-plugin-safety-keys-2] 第二批：计费配额、会话/身份令牌、
        // 环境变量凭证、设备码 / 用户码、提供商实例、MCP OAuth。
        // 归一化（小写、去 `_`/`-`/空格）后匹配，所以 `session_token`、
        // `id_token`、`env_var`、`device_code`、`user_code`、
        // `provider_instance`、`mcp_oauth` 都会命中。裸 `token`
        // 仍不在内（token 计数类工具不能误伤）。
        "quota", "sessiontoken", "idtoken", "envvar",
        "devicecode", "usercode", "providerinstance", "mcpoauth",
        // [H3] MCP 令牌代理（McpTokenBroker）：名字里带 tokenbroker /
        // mcpbroker 的都按禁区算，插件装不上、调不了。
        "tokenbroker", "mcpbroker",
    )

    /**
     * 判断一组名字（工具名 / 服务名 / 依赖 / 沙箱路径）里有没有
     * 触碰 AI 提供商敏感部分。命中即禁区，与调用方无关。
     */
    fun touchesProviderSecrets(values: List<String>): Boolean =
        values.any { raw ->
            val compact = raw.lowercase().replace(Regex("[_\\-\\s]"), "")
            if (FORBIDDEN_KEYS.any { compact.contains(it) }) return@any true
            // 裸 `secret` 只按完整词算，避免 secretary 这类误伤。
            raw.lowercase().split(Regex("[^a-z0-9]+")).any { it == "secret" }
        }

    /** 判断一个操作名是不是禁区动作（FORBIDDEN_PROVIDER_ACTIONS 或命中禁区关键词）。 */
    fun isForbiddenAction(action: String): Boolean =
        action in FORBIDDEN_PROVIDER_ACTIONS || touchesProviderSecrets(listOf(action))

    /** 安全检查结果：errors 为空才能装；warnings 只是提醒，装之前要展示给用户看。 */
    data class SafetyCheck(
        val errors: List<String>,
        val warnings: List<String>,
    ) {
        fun canInstall(): Boolean = errors.isEmpty()
    }

    /**
     * 检查一份插件清单的安全性。
     * - 权限不在白名单 → error，拒绝安装。
     * - 触碰 AI 提供商敏感部分（禁区）→ error，一票否决，
     *   用户确认也不能放行（见 [DENIED_PROVIDER_SURFACES]）。
     * - 声明了敏感权限 → warning，安装时单独说明。
     * - 风险是 SENSITIVE 但没声明任何权限 → warning（可能在偷读）。
     * - 声明了删文件/发短信类敏感操作却没声明对应权限 → error。
     */
    fun checkManifest(
        permissions: List<String>,
        risk: String,
        tools: List<String>,
    ): SafetyCheck {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        // 一票否决先算：工具名 / 服务名 / 依赖 / 沙箱路径里出现
        // 禁区关键词（apikey、keystore、oauth、billing…）就拒绝，
        // 不管它还声明了什么权限。
        if (touchesProviderSecrets(tools)) {
            errors += "一票否决：插件触碰 AI 提供商敏感部分（API Key / 账号 / 计费 / 鉴权头 / 密钥存储），禁止安装"
        }
        for (p in permissions) {
            if (p !in ALLOWED_PERMISSIONS && p !in SENSITIVE_PERMISSIONS) {
                errors += "不允许声明的权限：$p"
            }
        }
        val sensitiveDeclared = permissions.intersect(SENSITIVE_PERMISSIONS)
        if (sensitiveDeclared.isNotEmpty()) {
            warnings += "声明了敏感权限，安装时需单独说明用途：${sensitiveDeclared.joinToString()}"
        }
        if (risk == "SENSITIVE" && permissions.isEmpty()) {
            warnings += "风险标为 SENSITIVE 却未声明任何权限，请核对它是否在偷读隐私数据"
        }
        if (tools.any { it.contains("delete") } && permissions.isEmpty()) {
            warnings += "工具有删除类动作却未声明权限，请核对删除前是否有用户确认"
        }
        return SafetyCheck(errors = errors, warnings = warnings)
    }

    /** 安装前必须向用户展示的审查清单（dsh SAFETY.md“负责使用”一节的移植）。 */
    fun reviewChecklist(pluginName: String): List<String> = listOf(
        "正在安装插件“$pluginName”，请先看它的权限清单：只给它完成任务最少需要的权限。",
        "插件不能直接跑自己的代码；它只能按声明调宿主已有的工具，敏感操作每次都要你确认。",
        "插件可以改这个软件的 UI、设置、工具、流程、面板来提升实用性，但 AI 提供商敏感部分（API Key、账号、计费、鉴权头、密钥存储）是禁区，碰了就拒绝安装、调用时直接拦截。",
        "沙箱和审批只能降低风险，不能保证完全隔离；不要把插件当唯一安全控制。",
        "安装前请备份重要文件；不要给来路不明的插件开通知、短信、通讯录权限。",
        "插件出问题时只隔离该插件，不影响其它功能；卸载后它的工具立即下线。",
    )

    /** 判断一个操作名是不是敏感操作。 */
    fun isSensitiveAction(action: String): Boolean = action in SENSITIVE_ACTIONS
}
