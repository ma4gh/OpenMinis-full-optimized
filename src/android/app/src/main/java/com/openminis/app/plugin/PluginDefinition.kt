package com.openminis.app.plugin

/**
 * 008 插件定义：一个插件长什么样（直接移植 dsh 的插件模型）。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），docs/architecture.md
 * 的 Cordis 章节与 AGENTS.md 的 Repository layout。
 * 原话要点（只读网页核对 2026-12-05）：
 * - "plugins contribute services, typed events, and reversible
 *   effects to a shared context"——插件向共享上下文贡献服务、
 *   类型化事件和可逆效果。
 * - "Every part of the product is a plugin, including the model
 *   adapter, the tool registry, the session log, and the agent
 *   loop itself, so each is replaceable from configuration."
 *   ——连模型适配器、工具注册表、会话日志、Agent 循环本身
 *   都是插件，都能从配置里换掉。
 * - "There is no privileged core to patch: you extend dsh by
 *   mounting a plugin beside the others"——没有特权核心可改，
 *   扩展就是在旁边再挂一个插件。
 * - 包按 `@deepseek-ai/dsh-<name>` 命名，分组在
 *   `packages/<group>/<pkg>/`，例如 core/tools、core/session、
 *   skill、mcp、compaction、subagent、sandbox、shell。
 *
 * 落到 OpenMinis Android 上（只改平台适配）：
 * - dsh 的包名 `@deepseek-ai/dsh-tools` 改成插件 id
 *   `minis.tools` / `minis.skill` 这种反向域名。
 * - dsh 用 TypeScript + Node 动态挂载；Android 上没有动态
 *   代码加载的同等物，本块只做**静态注册表里的插件模型**
 *   （编译进 APK 的插件 + 用户开关），不做运行时 dex 加载。
 * - 本文件只定义数据，不执行动作、不碰 Android 框架，
 *   可在 JVM 单元测试里直接跑。
 *
 * 未核实点：
 * - 1.15 原有工具注册表、Skills 加载、MCP 客户端的文件名
 *   与注册方式未核实；本块不假设它们存在，接入时以仓库
 *   实际代码为准（见 008 README）。
 */
object PluginDefinition {

    /**
     * 插件 id 的合法形状：小写字母 / 数字开头，后面只允许小写字母、
     * 数字、`.`、`_`、`-`。`/` 与 `..` 被禁掉是关键：id 直接拼进
     * 落盘目录名（PluginInstallFlow.landFiles），一个含 `/` 或 `..`
     * 的 id 就是目录穿越。内置 id（`minis.tools`、`minis.example.*`）
     * 都符合这个形状。
     */
    val PLUGIN_ID_REGEX: Regex = Regex("^[a-z0-9][a-z0-9._-]*$")

    /** [PLUGIN_ID_REGEX] 的纯判断版（安装校验用，不抛异常）。 */
    fun isValidPluginId(id: String): Boolean = PLUGIN_ID_REGEX.matches(id)

    /** 插件 id：反向域名 + 短名，例如 `minis.tools`。跨边界的不透明 id，一律用它，不用裸 String。 */
    @JvmInline
    value class PluginId(val value: String) {
        init {
            require(value.isNotBlank()) { "插件 id 不能为空" }
            require(isValidPluginId(value)) { "插件 id 不合法（只允许小写字母/数字开头，后跟小写字母、数字、.、_、-）：$value" }
        }

        override fun toString(): String = value
    }

    /** 插件种类：按 dsh 的 packages 分组映射到 OpenMinis。 */
    enum class PluginKind {
        /** 模型可调的工具（005 的 5 个工具、shell、文件、浏览器都属此类）。 */
        TOOL,

        /** Skill：SKILL.md 文件夹，按需加载（dsh packages/skill）。 */
        SKILL,

        /** MCP 外部工具（dsh packages/mcp）。 */
        MCP,

        /** 原生能力：沙箱 / proot / rclone / FFmpeg 等（dsh sandbox/shell）。 */
        NATIVE,

        /** 模型适配器：provider + 模型路由（dsh llm）。 */
        MODEL,

        /** 会话/记忆/压缩：session log、compaction（dsh core/session、compaction）。 */
        SESSION,

        /** 子代理 / 团队协作（dsh subagent/team）。 */
        SUBAGENT,

        /** 界面 / 交互扩展（dsh host/client、interaction）。 */
        UI,
    }

    /** 插件来源：决定它能不能被用户卸载、以及出了问题找谁。 */
    enum class PluginSource {
        /** 内置：随 APK 编译进来的核心插件，不可卸载，只能禁用。 */
        BUILTIN,

        /** 随包分发：像 dsh 的 bundle 一样随某个功能包一起下发。 */
        BUNDLED,

        /** 用户自装：用户自己加的 Skill / MCP / 插件清单。 */
        USER,
    }

    /** 插件生命周期状态。FAILED 是隔离态，不是删除态。 */
    enum class PluginState {
        /** 已声明，未加载。 */
        NOT_LOADED,

        /** 正在加载（校验 manifest、解析配置、注册服务）。 */
        LOADING,

        /** 已加载且可用。 */
        READY,

        /** 用户或配置禁用。 */
        DISABLED,

        /** 加载失败或运行时被隔离：只影响本插件，不拖垮整个 Agent。 */
        FAILED,

        /** 正在卸载：注册的效果正在逐个反向撤销。 */
        UNLOADING,
    }

    /** 语义化版本：`主.次.补`，只做数字比较，不做范围表达式。 */
    data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
        override fun compareTo(other: SemVer): Int =
            compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

        override fun toString(): String = "$major.$minor.$patch"

        companion object {
            /** 解析 `"1.2.3"`；格式不对返回 null（调用方按“版本未知”处理，不抛）。 */
            fun parse(raw: String?): SemVer? {
                val parts = raw?.trim()?.split(".") ?: return null
                if (parts.size != 3) return null
                val nums = parts.map { it.toIntOrNull() ?: return null }
                if (nums.any { it < 0 }) return null
                return SemVer(nums[0], nums[1], nums[2])
            }
        }
    }

    /**
     * 插件清单（manifest）：一个插件的静态声明。
     *
     * 对应 dsh 里每个包 `package.json` 下的 `dsh` 字段声明
     * （`dsh.profile` 列 bundle、`dsh.bundle` 指 patch 文件），
     * 以及 AGENTS.md 的约定：插件不写死可调参数，部署时
     * 会变的选项必须是可验证的 Config 字段（见 PluginConfig）。
     */
    data class PluginManifest(
        val id: PluginId,
        val name: String,
        val version: SemVer,
        val description: String,
        val kind: PluginKind,
        val source: PluginSource,
        /** 本插件提供的服务名（capability seam 的 Definition 名），例如 `tools.app_manager`。 */
        val provides: List<String> = emptyList(),
        /** 本插件依赖的服务名；依赖的服务没人提供时，加载阶段就大声失败（见 PluginIsolation）。 */
        val requires: List<String> = emptyList(),
        /** 所需 Android 权限常量字符串（可为空）；与 005 的 ToolDef.permission 同义。 */
        val permissions: List<String> = emptyList(),
        /** 风险等级沿用 005 的三分法字符串（READ_ONLY / WRITE_USER_CONFIRMED / SENSITIVE），不另造枚举。 */
        val risk: String = "READ_ONLY",
        /** 默认是否启用。BUILTIN 核心插件建议 true；USER 自装建议 false，等用户手动开。 */
        val enabledByDefault: Boolean = true,
        /** 兼容的 OpenMinis 数据格式版本（单调递增，见 PluginDiscovery）；为 0 表示未声明。 */
        val schemaVersion: Int = 0,
    ) {
        /** 清单自检：名字/描述非空；写或敏感插件必须要求用户确认（由调用方把 requiresUserConsent 写进 config）。 */
        fun isWellFormed(): Boolean {
            if (name.isBlank() || description.isBlank()) return false
            if (provides.any { it.isBlank() } || requires.any { it.isBlank() }) return false
            if (provides.intersect(requires.toSet()).isNotEmpty()) return false
            return true
        }

        /** 工具类插件的模型可见名：`<插件 id>.<工具名>`，避免两个插件撞工具名。 */
        fun toolName(tool: String): String = "${id.value}.$tool"
    }

    /**
     * 插件配置：部署时可变的选项。
     *
     * 对应 dsh AGENTS.md："No hardcoded tunables in plugins:
     * deployment-varying choices are validated Config fields
     * changeable from cordis.yml; a DEFAULT_* constant or test
     * hook is not configurability."——插件里不许写死可调参数，
     * 部署时变的选项必须是可验证的 Config 字段。
     * 本块只做“字段 + 校验”，不做 YAML 解析（Android 上配置
     * 存在 DataStore / 文件里，由调用方读写）。
     */
    data class PluginConfig(
        val fields: Map<String, String> = emptyMap(),
    ) {
        fun string(key: String, default: String): String = fields[key] ?: default

        fun int(key: String, default: Int): Int = fields[key]?.toIntOrNull() ?: default

        fun boolean(key: String, default: Boolean): Boolean =
            fields[key]?.lowercase()?.let { it == "true" || it == "1" } ?: default

        /**
         * 校验：必填字段缺失、数值越界都返回错误列表，不抛异常。
         * @param required 必填字段名；@param intRanges 数值字段的闭区间。
         */
        fun validate(
            required: List<String> = emptyList(),
            intRanges: Map<String, IntRange> = emptyMap(),
        ): List<String> {
            val errors = mutableListOf<String>()
            for (key in required) {
                if (fields[key].isNullOrBlank()) errors += "缺少必填配置：$key"
            }
            for ((key, range) in intRanges) {
                val raw = fields[key] ?: continue
                val n = raw.toIntOrNull()
                if (n == null) errors += "配置 $key 不是整数：$raw"
                else if (n !in range) errors += "配置 $key 超出范围 $range：$n"
            }
            return errors
        }
    }
}
