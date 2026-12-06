package com.openminis.app.plugin

/**
 * 008 工具适配器：把 005 的工具、Skills、MCP、原生工具
 * 统一成插件接口。
 *
 * 背景：005 给了五个新工具（ToolRegistry005 + ToolDefinition），
 * 006 给了 Skills / MCP 的思路，1.15 原生还有 shell、文件、
 * 浏览器等工具。它们各有各的注册方式，Agent 要调哪个就得
 * 知道哪套注册表。DSH 的做法是：所有能力都是插件贡献的，
 * 模型可见的工具都从 `ctx.tools` 这一个注册表出来
 * （docs/architecture.md 的 "Where new behavior goes"：
 * "Add a model-facing capability: register on `ctx.tools`;
 * its schema joins prompt assembly"）。
 *
 * 本文件只定义“怎么把一个工具挂到插件上”，不执行动作：
 * - PluginTool：一个插件贡献的工具（名字已按插件加前缀，
 *   避免两个插件撞名）。
 * - 005 的 ToolDef、Skill（SKILL.md）、MCP 工具、原生工具，
 *   都先转成 PluginTool 再注册进 PluginRegistry；注册表
 *   是唯一的模型可见工具来源。
 * - 懒加载：工具的 schema（参数表）只在插件启用时才拼进
 *   prompt；禁用的插件的工具不进 prompt，模型看不到它。
 *
 * 本文件不直接依赖 005 的 ToolDefinition（避免 008 单独
 * 应用时还要先贴 005）：调用方按下面的 ParamRef 把 005
 * 的 ToolDef / Skill / MCP 定义映射过来，见 `fromLegacy`。
 */
object PluginToolAdapter {

    /** 参数定义（与 005 的 ParamDef 同义，去掉了对 005 的依赖）。 */
    data class ParamRef(
        val name: String,
        /** 取值：STRING / INT / LONG / BOOLEAN。 */
        val type: String,
        val description: String,
        val required: Boolean = false,
    )

    /** 一个插件贡献的工具。 */
    data class PluginTool(
        /** 所属插件 id。 */
        val pluginId: String,
        /** 插件内的工具名（不含前缀，例如 `list`）。 */
        val toolName: String,
        val description: String,
        val params: List<ParamRef> = emptyList(),
        /** 风险等级字符串：READ_ONLY / WRITE_USER_CONFIRMED / SENSITIVE（沿用 005）。 */
        val risk: String = "READ_ONLY",
        /** 所需 Android 权限（可为空）。 */
        val permission: String? = null,
        /** 写 / 敏感操作是否需要用户逐次确认。 */
        val requiresUserConsent: Boolean = false,
    ) {
        /** 模型可见的完整工具名：`<插件 id>.<工具名>`。 */
        fun fullName(): String = "$pluginId.$toolName"

        fun isWellFormed(): Boolean {
            if (pluginId.isBlank() || toolName.isBlank() || description.isBlank()) return false
            if (toolName.contains(" ") || toolName.contains(".")) return false
            if (risk != "READ_ONLY" && !requiresUserConsent) return false
            return params.all { it.name.isNotBlank() }
        }
    }

    /**
     * 从旧格式映射过来：调用方把 005 的 ToolDef（或 Skill /
     * MCP 的同名定义）按字段填进来。
     * @param legacyParams 旧定义的参数表，每项是
     *   Triple(参数名, 类型字符串, 描述)，required 另传。
     */
    fun fromLegacy(
        pluginId: String,
        toolName: String,
        description: String,
        legacyParams: List<Triple<String, String, String>>,
        requiredParams: Set<String> = emptySet(),
        risk: String = "READ_ONLY",
        permission: String? = null,
        requiresUserConsent: Boolean = false,
    ): PluginTool = PluginTool(
        pluginId = pluginId,
        toolName = toolName,
        description = description,
        params = legacyParams.map { (name, type, desc) ->
            ParamRef(name, type, desc, required = name in requiredParams)
        },
        risk = risk,
        permission = permission,
        requiresUserConsent = requiresUserConsent,
    )

    /**
     * 拼模型可见的工具表：只含 READY 且已启用的插件的工具，
     * 按插件 id + 工具名排序；重名（完整工具名相同）时
     * 先注册的赢，后面的进 conflicts。
     */
    fun visibleTools(
        tools: List<PluginTool>,
        usablePluginIds: Set<String>,
    ): Pair<List<PluginTool>, List<String>> {
        val seen = LinkedHashMap<String, PluginTool>()
        val conflicts = mutableListOf<String>()
        for (tool in tools.sortedWith(compareBy({ it.pluginId }, { it.toolName }))) {
            if (tool.pluginId !in usablePluginIds) continue
            val full = tool.fullName()
            if (full in seen) conflicts += "工具重名被跳过：$full（插件 ${tool.pluginId}）"
            else seen[full] = tool
        }
        return seen.values.toList() to conflicts
    }

    /** Skill 工具的命名约定：SKILL.md 里的 skill 名就是工具名，插件 id 是 skill 所在插件的 id。 */
    fun skillToolName(pluginId: String, skillName: String): String = "$pluginId.$skillName"
}
