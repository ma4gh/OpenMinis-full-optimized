package com.openminis.app.plugin

import android.content.Context
import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.AgentToolParam
import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/**
 * 008 插件宿主：插件系统在应用里的唯一入口（删老路换新路的插件一侧）。
 *
 * 之前的问题：PluginRegistry / PluginInstaller / PluginToolAdapter
 * 在 /plugin/ 外零引用——没有入口、没有 UI、没有注册，插件工具
 * 模型永远看不到。本文件是补上的那一环：
 *
 * - [init]：MinisApp 启动时（IO 线程）调一次。注册 3 个内置示例
 *   插件（PluginExamples），把它们的入口脚本落盘到
 *   filesDir/minis-global/plugins/<id>/，并解析 tools.json。
 * - [toAgentToolDefinitions]：已启用插件的可见工具 → AgentToolDefinition，
 *   由 AgentTools.makeAgentTools() 拼进统一注册表。
 * - [promptBullets]：可见插件工具的 prompt 行（和 005 的 bullets 同级）。
 * - [buildPluginCommand]：插件工具调用 → 沙箱内可执行的 argv
 *   （ScriptRunner.buildCommand）；ChatViewModel 的分发分支用它
 *   拼出 shell 命令，走已有的沙箱 shell 执行路。
 * - [ourSkills]：下面“我们的技能”面板的数据源（SkillsManagementScreen
 *   下半区），与 SkillRepository 的原版技能完全分开。
 *
 * 权限边界（02:16 的定稿，见 PluginSafety）：
 * - 插件能改 UI/设置/工具/流程/面板等一切提升实用性的地方；
 * - 禁区是 AI 提供商敏感部分（API Key、提供商账号、计费/订阅、
 *   鉴权头、密钥存储、提供商配置敏感字段）。安装时
 *   PluginInstaller.checkManifest 一票否决；运行时插件脚本只在
 *   沙箱里跑，沙箱挂载里根本没有提供商密钥所在的路径
 *   （/var/minis 只挂 memory/skills/shared/mcp-servers/plugins，
 *   见 SessionMounts.GLOBAL_SUBDIRS），脚本读不到也导不出。
 * - 内置示例插件默认启用（它们随应用发布，不是用户自装的；
 *   用户自装插件仍默认禁用，等用户手动开，见 PluginInstaller）。
 */
object PluginHost {

    /** “我们的技能”面板的一行：只来自 PluginRegistry，绝不进 SkillRepository。 */
    data class OurSkill(
        val pluginId: String,
        val name: String,
        val description: String,
        val version: String,
        val enabled: Boolean,
        val tools: List<String>,
        val failedReason: String? = null,
    )

    /** 全局唯一的插件注册表。Agent 与设置页都只认这一个。 */
    val registry = PluginRegistry()

    private val _ourSkills = MutableStateFlow<List<OurSkill>>(emptyList())
    val ourSkills: StateFlow<List<OurSkill>> = _ourSkills.asStateFlow()

    private val _pluginTools = MutableStateFlow<List<PluginToolAdapter.PluginTool>>(emptyList())
    val pluginTools: StateFlow<List<PluginToolAdapter.PluginTool>> = _pluginTools.asStateFlow()

    /** 插件 id → 入口信息（运行时 + 沙箱内入口路径），执行时用。 */
    private val entryById = LinkedHashMap<String, PluginEntry>()

    private data class PluginEntry(
        val runtime: String,
        val sandboxEntryPath: String,
        val tool: PluginToolAdapter.PluginTool,
    )

    @Volatile
    private var initialized = false

    /**
     * 启动初始化（幂等；MinisApp 在 IO 线程调）。注册内置示例插件，
     * 落盘入口脚本，解析 tools.json，刷新 ourSkills / pluginTools。
     * 只做文件写与内存注册，不碰网络、不读任何提供商密钥。
     */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        for (example in PluginExamples.allExamples()) {
            registerExample(context, example)
        }
        refresh()
    }

    /** 供以后“安装用户插件”的 UI 调：注册一个已安装插件的清单与入口信息。 */
    fun registerInstalled(
        manifest: PluginManifest,
        runtime: String,
        sandboxEntryPath: String,
        tools: List<PluginToolAdapter.PluginTool>,
    ) {
        // PluginInstaller.install() 在安装成功时已经把清单注册进表并默认
        // 禁用；这里只补入口与工具，不重复注册（重复注册会被注册表拒绝，
        // 还会丢掉 install() 设好的禁用状态）。
        if (registry.find(manifest.id) == null) {
            registry.register(manifest)
        }
        for (tool in tools) {
            entryById["${manifest.id.value}.${tool.toolName}"] =
                PluginEntry(runtime, sandboxEntryPath, tool)
        }
        _pluginTools.value = (_pluginTools.value + tools)
            .distinctBy { it.fullName() }
        refresh()
    }

    private fun registerExample(context: Context, example: PluginExamples.ExamplePlugin) {
        val installManifest = example.manifest
        val manifest = installManifest.toPluginManifest()
        val id = manifest.id.value
        // 内置示例随应用发布：注册后显式启用（用户自装插件仍默认禁用）。
        registry.register(manifest)
        registry.setEnabled(manifest.id, true)

        // 入口脚本落盘：filesDir/minis-global/plugins/<id>/…
        // 该目录已加进 SessionMounts.GLOBAL_SUBDIRS，沙箱内可见为
        // /var/minis/plugins/<id>/…（脚本只能在沙箱里跑）。
        val pluginDir = File(context.filesDir, "minis-global/plugins/$id")
        val entryFile = File(pluginDir, installManifest.entryFile)
        val sandboxEntryPath = "/var/minis/plugins/$id/${installManifest.entryFile}"
        runCatching {
            entryFile.parentFile?.mkdirs()
            writeIfChanged(entryFile, example.entrySource)
            writeIfChanged(File(pluginDir, "SKILL.md"), example.skillMarkdown)
            writeIfChanged(File(pluginDir, "tools.json"), example.toolsJson)
        }

        // tools.json → PluginTool（008 之前只有格式说明，没有解析器）。
        val tools = parseToolsJson(id, example.toolsJson, installManifest.risk)
        for (tool in tools) {
            entryById[tool.fullName()] =
                PluginEntry(installManifest.runtime, sandboxEntryPath, tool)
        }
        _pluginTools.value = (_pluginTools.value + tools).distinctBy { it.fullName() }
    }

    private fun writeIfChanged(file: File, content: String) {
        if (file.exists() && runCatching { file.readText() }.getOrNull() == content) return
        file.writeText(content)
    }

    /** tools.json 解析：{"tools":[{"name","description","params":[{"name","type","required"}]}]} */
    fun parseToolsJson(
        pluginId: String,
        toolsJson: String,
        risk: String,
    ): List<PluginToolAdapter.PluginTool> {
        val out = mutableListOf<PluginToolAdapter.PluginTool>()
        runCatching {
            val root = JSONObject(toolsJson)
            val arr = root.optJSONArray("tools") ?: return out
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val params = mutableListOf<PluginToolAdapter.ParamRef>()
                val pArr = t.optJSONArray("params")
                if (pArr != null) {
                    for (j in 0 until pArr.length()) {
                        val p = pArr.optJSONObject(j) ?: continue
                        params += PluginToolAdapter.ParamRef(
                            name = p.optString("name"),
                            type = p.optString("type", "STRING"),
                            description = p.optString("description", ""),
                            required = p.optBoolean("required", false),
                        )
                    }
                }
                val tool = PluginToolAdapter.PluginTool(
                    pluginId = pluginId,
                    toolName = t.optString("name"),
                    description = t.optString("description"),
                    params = params,
                    risk = risk,
                    requiresUserConsent = risk != "READ_ONLY",
                )
                // 注意：不能用 tool.isWellFormed() ——它拒绝含点的 toolName，
                // 但 008 的 tools.json 格式里工具名本身就带点（files.scan、
                // files.suggest_moves、web.summarize_text，见 PluginExamples
                // 与 manifest 的 tools 列表）。这里按 008 格式校验：三项非空
                // 即可；fullName() 是 "<插件 id>.<工具名>"，点多一级不影响
                // 唯一性与分发（分发按 fullName 全等匹配）。
                if (tool.pluginId.isNotBlank() && tool.toolName.isNotBlank() &&
                    tool.description.isNotBlank()
                ) {
                    out += tool
                }
            }
        }
        return out
    }

    /** 已启用插件的可见工具（去重、去冲突），按 PluginToolAdapter.visibleTools。 */
    fun visiblePluginTools(): List<PluginToolAdapter.PluginTool> {
        val usable = registry.listAll()
            .filter { registry.isUsable(it.id) }
            .map { it.id.value }
            .toSet()
        val (visible, _) = PluginToolAdapter.visibleTools(_pluginTools.value, usable)
        return visible
    }

    /** 可见插件工具 → AgentToolDefinition（拼进统一注册表用）。 */
    fun toAgentToolDefinitions(): List<AgentToolDefinition> =
        visiblePluginTools().map { tool ->
            val params = linkedMapOf<String, AgentToolParam>()
            params["tool_title"] = AgentToolParam(
                "string",
                "A concise 5-10 word summary of what this tool call does, shown to the user. Use the same language as the user.",
            )
            for (p in tool.params) {
                params[p.name] = AgentToolParam(
                    when (p.type.uppercase()) {
                        "INT", "LONG" -> "integer"
                        "BOOLEAN" -> "boolean"
                        else -> "string"
                    },
                    p.description,
                )
            }
            val required = mutableListOf("tool_title")
            required += tool.params.filter { it.required }.map { it.name }
            AgentToolDefinition(
                name = tool.fullName(),
                description = tool.description + "\n[插件工具，来源：${tool.pluginId}]",
                parameters = params,
                required = required,
                propertyOrdering = params.keys.toList(),
            )
        }

    /** 可见插件工具的 prompt 行；没有可见工具时返回空串。 */
    fun promptBullets(): String {
        val visible = visiblePluginTools()
        if (visible.isEmpty()) return ""
        return visible.joinToString("\n") { "- ${it.fullName()}: ${it.description}" }
    }

    /**
     * 插件工具调用 → 沙箱内 argv（ScriptRunner.buildCommand）。
     * 返回 null 表示该工具没有已注册的入口（未安装/未启用/无入口）。
     * 参数按 tools.json 里声明的顺序传给脚本；写操作由脚本自己
     * 只做建议、不直接改文件（示例插件的约定），宿主按用户确认后执行。
     */
    fun buildPluginCommand(
        fullToolName: String,
        argsJson: String,
    ): List<String>? {
        val entry = entryById[fullToolName] ?: return null
        val argsObj = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        val args = entry.tool.params.map { param ->
            argsObj.opt(param.name)?.toString().orEmpty()
        }
        return ScriptRunner.buildCommand(entry.runtime, entry.sandboxEntryPath, args)
    }

    /** shell 引用的 argv 拼成一条 shell 命令（单引号包裹，防注入）。 */
    fun shellQuotedCommand(argv: List<String>): String =
        argv.joinToString(" ") { arg ->
            "'" + arg.replace("'", "'\\''") + "'"
        }

    // ─── 技能面板（下半区）操作 ──────────────────────────────────────

    fun setEnabled(pluginId: String, enabled: Boolean): Boolean {
        val ok = registry.setEnabled(PluginId(pluginId), enabled)
        if (ok) refresh()
        return ok
    }

    fun uninstall(pluginId: String): Boolean {
        val ok = registry.unregister(PluginId(pluginId))
        if (ok) {
            _pluginTools.value = _pluginTools.value.filter { it.pluginId != pluginId }
            entryById.keys.removeAll { it.startsWith("$pluginId.") }
            refresh()
        }
        return ok
    }

    /** 从注册表重建“我们的技能”列表（启用/禁用/删除后都调一次）。 */
    fun refresh() {
        _ourSkills.value = registry.listAll().map { manifest ->
            val id = manifest.id.value
            OurSkill(
                pluginId = id,
                name = manifest.name,
                description = manifest.description,
                version = manifest.version.toString(),
                enabled = registry.isUsable(manifest.id),
                tools = _pluginTools.value
                    .filter { it.pluginId == id }
                    .map { it.fullName() },
                failedReason = registry.failedReason(manifest.id),
            )
        }
    }
}
