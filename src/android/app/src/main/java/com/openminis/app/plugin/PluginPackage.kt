package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginKind
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import com.openminis.app.plugin.PluginDefinition.PluginSource
import com.openminis.app.plugin.PluginDefinition.SemVer

/**
 * 008 插件包格式：OpenMinis 自己的格式，不是 DSH 的格式。
 *
 * DSH 的插件是 TypeScript 包（`@deepseek-ai/dsh-<name>`，
 * `package.json` 的 `dsh` 字段 + `cordis.yml`，Node 运行时
 * 动态挂载）。OpenMinis 是 Android Kotlin 应用，不能直接用
 * 那套格式。Minis 的格式是我们自己的（见下表）：
 *
 * | 维度 | DSH | Minis（本块） |
 * | --- | --- | --- |
 * | 包 | npm 包 `@deepseek-ai/dsh-<name>` | zip / 文件夹，根目录必须有 `manifest.json` |
 * | 声明 | `package.json` 的 `dsh` 字段 + `cordis.yml` | `manifest.json`（本文件定义的字段） |
 * | 入口 | TypeScript 插件代码，Cordis 挂载运行 | 见下：SKILL.md / tools.json / **脚本入口** |
 * | 执行 | 插件代码在 Node 里跑 | 插件脚本**只在 OpenMinis 已有的 Linux 沙箱里跑**，
 *   由统一的 ScriptRunner 按语言分发（见 ScriptRunner.kt） |
 * | 发现 | `dsh-plugin` topic、Plugin Manager | `PluginDiscovery`（内置 / 随包 / 用户自装三路） |
 * | 配置 | `cordis.yml` + patch 层 | `PluginConfig` + `PluginComposer` 的层 |
 *
 * 多语言入口（本次更新的关键点）：
 * Minis 的插件**不只限于 Kotlin / SKILL.md 文本**。插件包
 * 里可以带各种语言的脚本和程序，统一走沙箱执行：
 * - Python：`.py`，运行时 `python3`
 * - JavaScript / TypeScript：`.js` / `.mjs` / `.ts`，运行时 `node`
 *   （`.ts` 由宿主先用沙箱内的工具转译或直接拒绝，见 ScriptRunner）
 * - Shell：`.sh`，运行时 `bash`
 * - Go / Rust：源码 `.go` / `.rs`（宿主在沙箱内编译后跑），
 *   或已编译产物放 `bin/` 下（无后缀或 `.bin` 后缀）
 * - 通用沙箱命令：运行时 `sandbox`，入口就是一条沙箱内命令
 * 清单里必须声明：入口脚本的语言和运行时、入口文件、参数、
 * 超时、需要的文件权限和网络权限（见 InstallManifest）。
 * 安装时校验运行时在沙箱里是否可用（见 ScriptRunner 的
 * checkRuntime），不可用就给明确提示，不静默失败。
 *
 * 包结构（zip 或文件夹，二者内容相同）：
 * ```
 * <plugin-id>.zip
 * ├── manifest.json        # 必需，本文件定义的字段
 * ├── SKILL.md             # 可选
 * ├── tools.json           # 可选，声明式工具表
 * ├── scripts/             # 可选，入口脚本放这里（.py / .js / .sh / .go / .rs）
 * │   └── main.py
 * ├── bin/                 # 可选，已编译产物（无后缀或 .bin）
 * │   └── worker
 * ├── README.md            # 可选
 * └── assets/              # 可选，只放 .md / .json / .txt
 * ```
 * 安全红线（写死在 validatePackageEntries 里）：
 * - 宿主可直接加载的产物一律禁止：`.so` / `.dex` / `.apk` /
 *   `.jar` / `.class` / `.exe` / `.dll`——插件不能把代码
 *   加载进宿主 Android 进程，只能在沙箱里跑。
 * - 不允许绝对路径、`..` 穿越（名字含 `..` 或以 `/` 开头
 *   一律拒绝）；`fileAccess` 声明的路径也必须是沙箱内
 *   相对路径。
 * - 脚本只能在沙箱里跑，不能直接碰宿主 Android 系统 API；
 *   要调手机能力必须走 005 那套已授权的工具桥接（见
 *   PluginSafety 与 ScriptRunner 的 hostBridge 规则）。
 * - 包内文件数上限 200 个，单个文件上限由调用方在安装时
 *   再按字节数卡（本文件只做名字与数量检查，不读字节）。
 *
 * 校验与哈希：
 * - `manifest.json` 用本文件的小解析器读（只解析本格式
 *   用到的平铺字段、字符串数组、整数与布尔值，不做通用
 *   JSON 库，避免给应用加新依赖）。
 * - 签名/哈希不在本文件里算：安装时调用方把 zip 字节算出
 *   SHA-256（hex 小写），与 manifest 里声明的 `sha256`
 *   或安装请求里的期望值比对（见 PluginInstaller）。
 */
object PluginPackage {

    /** 包内允许的文件后缀（小写比较）。含脚本后缀。 */
    val ALLOWED_SUFFIXES: Set<String> = setOf(
        ".md", ".json", ".txt", ".yaml", ".yml",
        ".py", ".js", ".mjs", ".ts", ".sh", ".go", ".rs", ".bin",
    )

    /** 宿主可直接加载、因此禁止的产物后缀（小写比较）。 */
    val FORBIDDEN_SUFFIXES: Set<String> = setOf(
        ".so", ".dex", ".apk", ".jar", ".class", ".exe", ".dll", ".bat", ".ps1",
    )

    /** 插件可声明的运行时（manifest.json 的 `runtime` 字段取值）。 */
    val KNOWN_RUNTIMES: Set<String> = setOf(
        "none", "python3", "node", "bash", "sandbox", "go", "rust",
    )

    /** 包内文件数上限。 */
    const val MAX_ENTRIES: Int = 200

    /** manifest.json 在包内的固定路径。 */
    const val MANIFEST_PATH: String = "manifest.json"

    /** 脚本入口的默认超时（毫秒）。 */
    const val DEFAULT_TIMEOUT_MS: Int = 30_000

    /** 脚本入口的超时上限（毫秒）：超过这个值安装时直接拒绝。 */
    const val MAX_TIMEOUT_MS: Int = 300_000

    /**
     * 安装用清单：`manifest.json` 的字段。
     * 与 PluginDefinition.PluginManifest 的区别：这个是
     * “磁盘上的 JSON 格式”，多了作者、入口、运行时、哈希
     * 等安装时才需要的字段；PluginManifest 是“注册表里的
     * 运行时声明”，安装成功后由本清单转过去（见 toPluginManifest）。
     */
    data class InstallManifest(
        val id: String,
        val name: String,
        val version: SemVer,
        val author: String,
        val description: String,
        /** 入口种类：`skill`（只有 SKILL.md）、`tool`（只有 tools.json）、`skill+tool`、`script`（有脚本入口）。 */
        val entry: String,
        /** 声明的工具名（tools.json 里的工具名，不含插件前缀；注册时自动加前缀）。 */
        val tools: List<String> = emptyList(),
        /** 提供的服务名（capability seam 的 Definition 名）。 */
        val provides: List<String> = emptyList(),
        /** 依赖的服务名或插件 id（`plugin:<id>` 或服务名）。 */
        val requires: List<String> = emptyList(),
        /** 所需 Android 权限常量字符串。 */
        val permissions: List<String> = emptyList(),
        /** 风险等级：READ_ONLY / WRITE_USER_CONFIRMED / SENSITIVE（沿用 005）。 */
        val risk: String = "READ_ONLY",
        /** 兼容的数据格式版本（单调递增）。 */
        val schemaVersion: Int = 0,
        /** 包内容的 SHA-256（hex 小写，可空；为空表示安装时不校验哈希，见 README 的风险说明）。 */
        val sha256: String? = null,
        val kind: PluginKind = PluginKind.TOOL,
        val source: PluginSource = PluginSource.USER,
        /** 入口脚本的运行时：`none` / `python3` / `node` / `bash` / `sandbox` / `go` / `rust`。 */
        val runtime: String = "none",
        /** 入口文件在包内的相对路径，例如 `scripts/main.py`；runtime 为 none 时为空。 */
        val entryFile: String? = null,
        /** 脚本入口的超时（毫秒），默认 30_000，上限 300_000。 */
        val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        /** 脚本是否需要网络（沙箱内联网）。为 true 时安装要单独提示，运行时由沙箱网络策略管。 */
        val needsNetwork: Boolean = false,
        /** 脚本可访问的沙箱内相对路径（例如 `workspace/inbox`）；必须是相对路径，不含 `..`。 */
        val fileAccess: List<String> = emptyList(),
    ) {
        /** 转成注册表用的运行时刻清单。 */
        fun toPluginManifest(): PluginManifest = PluginManifest(
            id = PluginDefinition.PluginId(id),
            name = name,
            version = version,
            description = description,
            kind = kind,
            source = source,
            provides = provides,
            requires = requires.filter { !it.startsWith("plugin:") },
            permissions = permissions,
            risk = risk,
            enabledByDefault = false,
            schemaVersion = schemaVersion,
        )

        /** 自检：名字/作者/描述非空；入口与运行时一致；超时在范围内；fileAccess 都是沙箱内相对路径。 */
        fun isWellFormed(): Boolean {
            if (id.isBlank() || name.isBlank() || author.isBlank() || description.isBlank()) return false
            if (entry !in setOf("skill", "tool", "skill+tool", "script")) return false
            if (runtime !in KNOWN_RUNTIMES) return false
            if (runtime == "none" && entry == "script") return false
            if (runtime != "none" && entryFile.isNullOrBlank()) return false
            if (timeoutMs <= 0 || timeoutMs > MAX_TIMEOUT_MS) return false
            if (tools.any { it.isBlank() || it.contains(" ") }) return false
            if (provides.any { it.isBlank() } || requires.any { it.isBlank() }) return false
            if (fileAccess.any { it.isBlank() || it.startsWith("/") || it.contains("..") }) return false
            return true
        }
    }

    /**
     * 校验包内文件清单（只看名字，不读内容）。
     * 返回错误列表；空表示通过。
     */
    fun validatePackageEntries(entryNames: List<String>): List<String> {
        val errors = mutableListOf<String>()
        if (entryNames.isEmpty()) errors += "插件包是空的"
        if (entryNames.size > MAX_ENTRIES) errors += "插件包文件数超过上限 $MAX_ENTRIES：${entryNames.size}"
        if (MANIFEST_PATH !in entryNames) errors += "插件包缺少 $MANIFEST_PATH"
        val hasSkill = "SKILL.md" in entryNames
        val hasTools = "tools.json" in entryNames
        val hasScript = entryNames.any { isScriptEntry(it) }
        if (!hasSkill && !hasTools && !hasScript) errors += "插件包至少要有 SKILL.md、tools.json 或脚本入口其中之一"
        for (name in entryNames) {
            if (name.startsWith("/") || name.contains("..")) {
                errors += "非法路径（绝对路径或穿越）：$name"
                continue
            }
            val lower = name.lowercase()
            if (lower.startsWith("bin/") && !lower.contains(".")) {
                continue // bin/ 下无后缀文件视为已编译产物，允许（只在沙箱里跑）
            }
            val suffix = "." + lower.substringAfterLast(".", "")
            if (suffix in FORBIDDEN_SUFFIXES) {
                errors += "禁止的宿主可加载产物：$name"
                continue
            }
            if (suffix !in ALLOWED_SUFFIXES) {
                errors += "不允许的文件类型：$name"
            }
        }
        return errors
    }

    /** 是不是脚本入口文件（.py / .js / .mjs / .ts / .sh / .go / .rs）。 */
    fun isScriptEntry(name: String): Boolean {
        val lower = name.lowercase()
        return listOf(".py", ".js", ".mjs", ".ts", ".sh", ".go", ".rs").any { lower.endsWith(it) }
    }

    /** 按入口文件后缀推断运行时；推断不出返回 null。 */
    fun inferRuntime(entryFile: String): String? = when {
        entryFile.endsWith(".py") -> "python3"
        entryFile.endsWith(".js") || entryFile.endsWith(".mjs") -> "node"
        entryFile.endsWith(".ts") -> "node"
        entryFile.endsWith(".sh") -> "bash"
        entryFile.endsWith(".go") -> "go"
        entryFile.endsWith(".rs") -> "rust"
        entryFile.startsWith("bin/") -> "sandbox"
        else -> null
    }

    /** 解析 manifest.json：只读本格式的平铺字段与字符串数组。失败返回 null（不抛异常）。 */
    fun parseManifestJson(json: String): InstallManifest? {
        val map = parseFlatObject(json) ?: return null
        val id = map["id"] as? String ?: return null
        // id 形状不对直接拒掉：id 会拼进落盘目录名，含 `/` 或 `..` 就是目录穿越。
        if (!PluginDefinition.isValidPluginId(id)) return null
        val name = map["name"] as? String ?: return null
        val version = SemVer.parse(map["version"] as? String) ?: return null
        val author = map["author"] as? String ?: return null
        val description = map["description"] as? String ?: return null
        val entry = (map["entry"] as? String) ?: "skill"
        @Suppress("UNCHECKED_CAST")
        val tools = (map["tools"] as? List<String>) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val provides = (map["provides"] as? List<String>) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val requires = (map["requires"] as? List<String>) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val permissions = (map["permissions"] as? List<String>) ?: emptyList()
        val risk = (map["risk"] as? String) ?: "READ_ONLY"
        val schemaVersion = (map["schemaVersion"] as? String)?.toIntOrNull() ?: 0
        val sha256 = map["sha256"] as? String
        val kind = when ((map["kind"] as? String)?.uppercase()) {
            "SKILL" -> PluginKind.SKILL
            "MCP" -> PluginKind.MCP
            "NATIVE" -> PluginKind.NATIVE
            "MODEL" -> PluginKind.MODEL
            "SESSION" -> PluginKind.SESSION
            "SUBAGENT" -> PluginKind.SUBAGENT
            "UI" -> PluginKind.UI
            else -> PluginKind.TOOL
        }
        val runtime = (map["runtime"] as? String) ?: "none"
        val entryFile = map["entryFile"] as? String
        val timeoutMs = (map["timeoutMs"] as? String)?.toIntOrNull() ?: DEFAULT_TIMEOUT_MS
        val needsNetwork = (map["needsNetwork"] as? String)?.let { it == "true" } ?: false
        @Suppress("UNCHECKED_CAST")
        val fileAccess = (map["fileAccess"] as? List<String>) ?: emptyList()
        return InstallManifest(
            id = id, name = name, version = version, author = author,
            description = description, entry = entry, tools = tools,
            provides = provides, requires = requires, permissions = permissions,
            risk = risk, schemaVersion = schemaVersion, sha256 = sha256, kind = kind,
            runtime = runtime, entryFile = entryFile, timeoutMs = timeoutMs,
            needsNetwork = needsNetwork, fileAccess = fileAccess,
        )
    }

    /** 生成 manifest.json（字段顺序固定，便于哈希与核对）。 */
    fun toManifestJson(m: InstallManifest): String {
        fun strList(list: List<String>): String =
            list.joinToString(",", "[", "]") { "\"${escape(it)}\"" }
        return buildString {
            append("{")
            append("\"id\":\"${escape(m.id)}\",")
            append("\"name\":\"${escape(m.name)}\",")
            append("\"version\":\"${m.version}\",")
            append("\"author\":\"${escape(m.author)}\",")
            append("\"description\":\"${escape(m.description)}\",")
            append("\"entry\":\"${escape(m.entry)}\",")
            append("\"tools\":${strList(m.tools)},")
            append("\"provides\":${strList(m.provides)},")
            append("\"requires\":${strList(m.requires)},")
            append("\"permissions\":${strList(m.permissions)},")
            append("\"risk\":\"${escape(m.risk)}\",")
            append("\"schemaVersion\":${m.schemaVersion},")
            append("\"kind\":\"${m.kind.name.lowercase()}\",")
            append("\"runtime\":\"${escape(m.runtime)}\",")
            append("\"timeoutMs\":${m.timeoutMs},")
            append("\"needsNetwork\":${m.needsNetwork},")
            append("\"fileAccess\":${strList(m.fileAccess)}")
            if (m.entryFile != null) append(",\"entryFile\":\"${escape(m.entryFile)}\"")
            if (m.sha256 != null) append(",\"sha256\":\"${escape(m.sha256)}\"")
            append("}")
        }
    }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")

    /**
     * 极小 JSON 对象解析器：只支持本格式用到的结构——
     * 顶层对象、字符串值、字符串数组、整数值、布尔值。
     * 不支持嵌套对象；遇到不支持的结构返回 null。
     */
    fun parseFlatObject(json: String): Map<String, Any>? {
        val text = json.trim()
        if (!text.startsWith("{") || !text.endsWith("}")) return null
        val body = text.substring(1, text.length - 1)
        val out = LinkedHashMap<String, Any>()
        var i = 0
        fun skipWs() {
            while (i < body.length && body[i].isWhitespace()) i++
        }
        fun parseString(): String? {
            if (i >= body.length || body[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < body.length) {
                val c = body[i++]
                if (c == '\\' && i < body.length) {
                    when (val e = body[i++]) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        else -> sb.append(e)
                    }
                } else if (c == '"') {
                    return sb.toString()
                } else {
                    sb.append(c)
                }
            }
            return null
        }
        while (true) {
            skipWs()
            if (i >= body.length) break
            if (body[i] == ',') {
                i++
                continue
            }
            val key = parseString() ?: return null
            skipWs()
            if (i >= body.length || body[i] != ':') return null
            i++
            skipWs()
            if (i >= body.length) return null
            when (body[i]) {
                '"' -> {
                    val v = parseString() ?: return null
                    out[key] = v
                }
                '[' -> {
                    i++
                    val list = mutableListOf<String>()
                    while (true) {
                        skipWs()
                        if (i < body.length && body[i] == ']') {
                            i++
                            break
                        }
                        if (i < body.length && body[i] == ',') {
                            i++
                            continue
                        }
                        val v = parseString() ?: return null
                        list += v
                    }
                    out[key] = list
                }
                else -> {
                    val start = i
                    while (i < body.length && (body[i].isLetterOrDigit() || body[i] == '-' || body[i] == '.')) i++
                    if (start == i) return null
                    out[key] = body.substring(start, i)
                }
            }
        }
        return out
    }
}
