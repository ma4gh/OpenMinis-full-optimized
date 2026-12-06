package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import com.openminis.app.plugin.PluginDefinition.PluginState

/**
 * 008 插件注册表：Cordis 共享上下文的 Android 移植。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），docs/architecture.md
 * 与 AGENTS.md。
 * 原话要点（只读网页核对 2026-12-05）：
 * - "Registrations are effects: every contribution goes through
 *   `ctx.effect()` / `ctx.on()`; a registry's `register()` returns
 *   the disposer, directly or through its documented registration
 *   handle."——注册就是效果，register() 返回撤销器（disposer）。
 * - "There is no privileged core to patch"——没有特权核心，
 *   注册表本身也是插件（dsh 的 `ctx.tools` 就是 core/tools 包）。
 * - "Give one session a different capability set: compose an
 *   agent preset; a service row there needs an `isolate` realm."
 *   ——给单个会话不同的能力集，要用 agent preset + isolate 域。
 * - `ctx.tools` 是“scoped tool registry and guarded execution
 *   pipeline”（有作用域的工具注册表 + 带守卫的执行管道）。
 *
 * 落到 OpenMinis 上（只改平台适配）：
 * - dsh 的 Cordis `ctx`（TypeScript 运行时共享上下文）改成
 *   本类的实例：一个 `PluginRegistry` 就是一个上下文。
 * - 全局注册表管内置/随包插件；每个会话再拿一个带
 *   `scopeId` 的子注册表（isolate 域），会话卸载时只撤销
 *   该域的效果，不动全局。
 * - dsh 的 disposer 是函数；Kotlin 里用 `Disposer` 接口
 *   （一个 `dispose()` 方法），语义相同：调一次撤销注册。
 * - 本类是纯逻辑，不碰 Android 框架，不做线程同步以外的
 *   任何事；多线程下调用方自己加锁，或每次操作都新建
 *   一个注册表实例。测试里用单线程。
 *
 * 规则（写死在本类里）：
 * 1. 同一个 id 只能注册一次；重复注册返回失败，不覆盖旧的。
 * 2. 版本冲突不静默：同 id 不同版本要先卸载旧版再注册新版。
 * 3. 注册时校验 manifest；校验不过直接拒绝，不进表。
 * 4. 注销（dispose）是可逆效果的反向：先把状态置 UNLOADING，
 *    再从表里删；已经删掉的 id 再次 dispose 是空操作。
 * 5. 失败的插件不进 READY 表：加载失败只记在 failed 表里，
 *    供 PluginIsolation 查，不影响其它插件。
 */
class PluginRegistry(
    /** 作用域 id：全局用 `"global"`，会话级用会话 id（isolate 域）。 */
    val scopeId: String = "global",
) {
    /** 注册的反向操作：调一次，撤销该次注册。重复调用是空操作。 */
    fun interface Disposer {
        fun dispose()
    }

    /** 注册结果：成功带 disposer，失败带原因（不抛异常）。 */
    sealed class RegisterResult {
        data class Ok(val disposer: Disposer) : RegisterResult()
        data class Rejected(val reason: String) : RegisterResult()
    }

    private data class Entry(
        val manifest: PluginManifest,
        var state: PluginState,
        var enabled: Boolean,
    )

    private val entries = LinkedHashMap<PluginId, Entry>()
    private val failed = LinkedHashMap<PluginId, String>()

    /** 已注册的插件数（READY + DISABLED + LOADING，不含 FAILED）。 */
    fun size(): Int = entries.size

    /** 失败表里的插件数。 */
    fun failedSize(): Int = failed.size

    /** 按 id 查清单，未注册返回 null。 */
    fun find(id: PluginId): PluginManifest? = entries[id]?.manifest

    /** 按 id 查状态：未注册返回 null；失败的插件查 failedReason。 */
    fun stateOf(id: PluginId): PluginState? = entries[id]?.state

    /** 失败原因：只对 FAILED 的插件有值。 */
    fun failedReason(id: PluginId): String? = failed[id]

    /** 是否启用（注册且 enabled=true 且状态是 READY）。 */
    fun isUsable(id: PluginId): Boolean {
        val e = entries[id] ?: return false
        return e.enabled && e.state == PluginState.READY
    }

    /**
     * 注册一个插件。成功后返回 disposer，调用方保存它，
     * 卸载时调 `disposer.dispose()`。
     *
     * 校验顺序：manifest 自检 → 依赖是否已注册（requires 里
     * 每一个服务都必须已有插件提供，否则拒绝）→ id 是否重复。
     * 依赖检查只查“服务名有没有人提供”，不查版本（版本冲突
     * 由 PluginDiscovery 在安装时查）。
     */
    fun register(manifest: PluginManifest): RegisterResult {
        if (!manifest.isWellFormed()) {
            return RegisterResult.Rejected("插件清单不合法：${manifest.id}")
        }
        if (entries.containsKey(manifest.id)) {
            return RegisterResult.Rejected("插件已注册：${manifest.id}，先卸载旧版再注册")
        }
        val provided = entries.values.flatMap { it.manifest.provides }.toSet()
        val missing = manifest.requires.filter { it !in provided }
        if (missing.isNotEmpty()) {
            return RegisterResult.Rejected("依赖的服务无人提供：${missing.joinToString()}")
        }
        val entry = Entry(manifest, PluginState.READY, manifest.enabledByDefault)
        entries[manifest.id] = entry
        failed.remove(manifest.id)
        var disposed = false
        return RegisterResult.Ok(Disposer {
            if (!disposed) {
                disposed = true
                unregister(manifest.id)
            }
        })
    }

    /** 标记一个插件加载失败：不进 READY 表，只记失败原因（隔离用）。 */
    fun markFailed(id: PluginId, reason: String) {
        entries.remove(id)
        failed[id] = reason
    }

    /** 卸载：先置 UNLOADING 再删。未注册返回 false。 */
    fun unregister(id: PluginId): Boolean {
        val entry = entries.remove(id) ?: return false
        entry.state = PluginState.UNLOADING
        return true
    }

    /** 启用 / 禁用：只改开关，不卸载；禁用的插件不进模型可见工具表。 */
    fun setEnabled(id: PluginId, enabled: Boolean): Boolean {
        val entry = entries[id] ?: return false
        entry.enabled = enabled
        return true
    }

    /** 按种类的插件清单（只含已注册的，不含 FAILED）。 */
    fun listByKind(kind: PluginDefinition.PluginKind): List<PluginManifest> =
        entries.values.filter { it.manifest.kind == kind }.map { it.manifest }

    /** 全部已注册清单（注册顺序）。 */
    fun listAll(): List<PluginManifest> = entries.values.map { it.manifest }

    /** 模型可见的工具提供方：READY 且已启用的插件提供的服务名。 */
    fun visibleServices(): List<String> =
        entries.values.filter { it.enabled && it.state == PluginState.READY }
            .flatMap { it.manifest.provides }

    /**
     * dump-config：像 `dsh --profile web --dump-config` 一样，
     * 把当前这棵插件树打印成可核对的清单。每一行都能被
     * PluginComposer 的 patch 按 id 替换（见 008 README）。
     */
    fun dumpConfig(): List<String> =
        entries.values.map { e ->
            "${e.manifest.id.value}@${e.manifest.version} " +
                "[${e.manifest.kind}] state=${e.state} " +
                "enabled=${e.enabled} provides=${e.manifest.provides.joinToString(",")}"
        }

    /** 建一个子注册表（isolate 域）：共享全局已注册的清单，但卸载只影响子域。 */
    fun childScope(childScopeId: String): PluginRegistry {
        val child = PluginRegistry(childScopeId)
        for (entry in entries.values) {
            child.entries[entry.manifest.id] =
                Entry(entry.manifest, entry.state, entry.enabled)
        }
        return child
    }
}
