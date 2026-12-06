package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginManifest

/**
 * 008 插件组合：Profile / Bundle / Patch 的分层组合（DSH 架构的移植）。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），docs/architecture.md
 * 的 Profiles and bundles 一节（只读网页核对 2026-12-05）：
 * - "A running `dsh` is a plugin tree composed at boot from
 *   ordered layers."——跑起来的 dsh 是一棵启动时按顺序层叠
 *   出来的插件树。
 * - "A **profile** is a named composition … It lists the bundles
 *   it stacks"——profile 是有名字的组合，列出它叠了哪些 bundle。
 * - "A **bundle** is a distribution format for Cordis config rows
 *   and the code they mount"——bundle 是配置行 + 代码的分发格式。
 * - "Layers apply to an empty entry list: the profile's ordered
 *   bundles, its `cordis.patch.yml`, the home patch, then
 *   `--patch` overlays. A patch targets a row by id and replaces
 *   its whole config, or inserts new rows."——层按顺序叠在空
 *   列表上：profile 的 bundles → patch 文件 → home patch →
 *   命令行 patch；patch 按 id 找到一行，整个替换它的配置，
 *   或插入新行。
 * - "YAML controls HMR: base enables config-only `dsh-hmr`"——
 *   只改配置可以热重载（HMR），改代码不行。
 *
 * 落到 OpenMinis 上（只改平台适配）：
 * - dsh 的 profile（web / headless / sdk / acp）改成 Minis 的
 *   profile（chat / headless / minimal）：chat 是默认全量，
 *   headless 是定时任务用的无界面组合，minimal 是只留核心
 *   工具的省电组合。
 * - dsh 的 bundle（npm 包里的 patch 文件）改成 Minis 的
 *   bundle（一个插件包 zip，或一组内置插件的集合名）。
 * - dsh 的 cordis.yml / patch 文件改成 Minis 的 Patch 数据
 *   （Replace / Insert / Disable 三种操作，按 id 定位）。
 * - 热重载只对“只改配置”有效：改了 manifest 的 enabled /
 *   配置字段可以不重启重载；改了脚本入口、换了版本必须
 *   重新安装（见 PluginInstaller 的更新流程）。
 */
object PluginComposer {

    /** 一个 profile：有名字的插件组合（启动时按顺序叠）。 */
    data class Profile(
        val name: String,
        /** 按顺序叠的 bundle 名（先叠的在下面，后叠的覆盖它）。 */
        val bundles: List<String> = emptyList(),
        /** 这个 profile 额外指定的插件 id（按顺序追加）。 */
        val plugins: List<String> = emptyList(),
    )

    /** 一个 bundle：分发单元（名字 + 它带进来的插件 id）。 */
    data class Bundle(
        val name: String,
        val pluginIds: List<String> = emptyList(),
    )

    /** Patch 操作：按 id 定位一行，整个替换、插入或禁用。 */
    sealed class PatchOp {
        /** 整个替换该 id 的插件配置（manifest 不变，只换 enabled / 配置字段）。 */
        data class Replace(val pluginId: PluginId, val enabled: Boolean) : PatchOp()

        /** 插入一个新插件（必须已在注册表里，否则插入失败）。 */
        data class Insert(val pluginId: PluginId) : PatchOp()

        /** 禁用该 id 的插件（不卸载，文件还在）。 */
        data class Disable(val pluginId: PluginId) : PatchOp()
    }

    /** 一次组合的结果：最终启用的插件 id（按层叠后的顺序），以及冲突说明。 */
    data class Composition(
        val enabledPlugins: List<PluginId>,
        /** 层叠时被后层覆盖掉的记录（便于核对，不算错误）。 */
        val overridden: List<String>,
        /** 无法解决的冲突（例如 patch 要禁用的插件根本不存在）。 */
        val conflicts: List<String>,
    )

    /**
     * 按层叠出最终组合。
     * 层顺序（后层覆盖前层）：内置 bundles → 随包 bundles →
     * profile.plugins → patches（按传入顺序）。
     */
    fun compose(
        bundles: List<Bundle>,
        profile: Profile,
        patches: List<PatchOp>,
        registry: PluginRegistry,
    ): Composition {
        val ordered = LinkedHashMap<PluginId, Boolean>()
        val overridden = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        fun apply(id: PluginId, enabled: Boolean, layer: String) {
            val prev = ordered.put(id, enabled)
            if (prev != null && prev != enabled) overridden += "$layer 覆盖了 $id 的启用状态：$prev -> $enabled"
        }
        for (bundle in bundles) {
            for (id in bundle.pluginIds) apply(PluginId(id), true, "bundle:${bundle.name}")
        }
        for (id in profile.plugins) apply(PluginId(id), true, "profile:${profile.name}")
        for (op in patches) {
            when (op) {
                is PatchOp.Replace -> {
                    if (registry.find(op.pluginId) == null) conflicts += "patch 要替换的插件不存在：${op.pluginId}"
                    else apply(op.pluginId, op.enabled, "patch")
                }
                is PatchOp.Insert -> {
                    if (registry.find(op.pluginId) == null) conflicts += "patch 要插入的插件不存在：${op.pluginId}"
                    else apply(op.pluginId, true, "patch")
                }
                is PatchOp.Disable -> {
                    if (registry.find(op.pluginId) == null) conflicts += "patch 要禁用的插件不存在：${op.pluginId}"
                    else apply(op.pluginId, false, "patch")
                }
            }
        }
        // 只保留注册表里有、且最终启用了的；没注册的一律不进最终组合。
        val enabled = ordered.filter { (id, on) ->
            on && registry.find(id) != null
        }.keys.toList()
        return Composition(enabledPlugins = enabled, overridden = overridden, conflicts = conflicts)
    }

    /** 判断一次改动是不是“只改配置”（可以热重载）：只改 enabled / 配置字段算，只改脚本入口或版本不算。 */
    fun isConfigOnlyChange(changedFields: List<String>): Boolean {
        val configFields = setOf("enabled", "config", "timeoutMs", "needsNetwork")
        return changedFields.isNotEmpty() && changedFields.all { it in configFields }
    }
}
