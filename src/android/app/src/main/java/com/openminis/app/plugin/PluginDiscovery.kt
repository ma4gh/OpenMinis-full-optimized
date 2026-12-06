package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.PluginKind
import com.openminis.app.plugin.PluginDefinition.PluginManifest
import com.openminis.app.plugin.PluginDefinition.PluginSource
import com.openminis.app.plugin.PluginDefinition.SemVer

/**
 * 008 插件发现：插件从哪来、怎么找、怎么判断能不能装。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），README 与 AGENTS.md
 * （只读网页核对 2026-12-05）：
 * - "Add the `dsh-plugin` topic to your plugin repository for
 *   discoverability."——给插件仓库打 `dsh-plugin` topic
 *   就能被发现。
 * - "Base includes Plugin Manager for Web and agents."
 *   ——基础层自带插件管理器。
 * - "Public APIs are pre-stable; … Follow version/status …
 *   Adjacent migration may add a version-named successor but
 *   never move, overwrite, or delete committed generations"
 *   ——公开 API 是 pre-stable，版本要单调递增，已发布的
 *   世代不移动、不覆盖、不删除。
 * - SQLite 用单调递增的 `SCHEMA_VERSION`。
 *
 * 落到 OpenMinis 上：
 * - 发现分三路：内置（随 APK 编译进来）、随包（随某个
 *   功能包下发）、用户自装（本地文件 / https 链接）。
 *   Minis 没有 npm / GitHub topic，清单由这三路拼出来。
 * - 兼容性用 schemaVersion 单调递增判断：新版 schema
 *   必须 ≥ 旧版，降级不允许；pre-stable 阶段的破坏性
 *   变更必须在清单里写清楚，不静默兼容旧版。
 */
object PluginDiscovery {

    /** 一条可发现的插件记录（清单 + 来源 + 是否已安装）。 */
    data class DiscoveredPlugin(
        val manifest: PluginManifest,
        val source: PluginSource,
        val installed: Boolean,
        /** 已装的版本（未安装为 null）。 */
        val installedVersion: SemVer?,
    ) {
        /** 有没有新版可用（候选版本大于已装版本）。 */
        fun hasUpdate(): Boolean =
            installedVersion != null && manifest.version > installedVersion
    }

    /**
     * 合并三路清单：内置、随包、用户自装。
     * 同 id 出现多次时，用户自装的优先于随包，随包优先于内置；
     * 后出现的覆盖前面的，覆盖记录进 overridden。
     */
    fun mergeSources(
        builtin: List<PluginManifest>,
        bundled: List<PluginManifest>,
        userInstalled: List<PluginManifest>,
    ): Pair<List<DiscoveredPlugin>, List<String>> {
        val merged = LinkedHashMap<PluginId, DiscoveredPlugin>()
        val overridden = mutableListOf<String>()
        fun put(list: List<PluginManifest>, source: PluginSource, installed: Boolean) {
            for (m in list) {
                val prev = merged[m.id]
                if (prev != null) overridden += "${m.id} 被 $source 的 ${m.version} 覆盖（原 ${prev.manifest.version}）"
                merged[m.id] = DiscoveredPlugin(m, source, installed, if (installed) m.version else null)
            }
        }
        put(builtin, PluginSource.BUILTIN, installed = true)
        put(bundled, PluginSource.BUNDLED, installed = true)
        put(userInstalled, PluginSource.USER, installed = true)
        return merged.values.toList() to overridden
    }

    /** 按种类过滤。 */
    fun filterByKind(plugins: List<DiscoveredPlugin>, kind: PluginKind): List<DiscoveredPlugin> =
        plugins.filter { it.manifest.kind == kind }

    /** 按关键字搜名字、描述、提供的服务（忽略大小写）。 */
    fun search(plugins: List<DiscoveredPlugin>, query: String): List<DiscoveredPlugin> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return plugins
        return plugins.filter { p ->
            p.manifest.name.lowercase().contains(q) ||
                p.manifest.description.lowercase().contains(q) ||
                p.manifest.provides.any { it.lowercase().contains(q) }
        }
    }

    /**
     * 兼容性检查：候选插件能不能装到当前这台机器上。
     * - schemaVersion 低于已装同 id 的版本 → 拒绝（不允许降级）。
     * - schemaVersion 为 0（未声明）→ 警告，不拒绝。
     */
    fun checkCompatibility(
        candidate: PluginManifest,
        installed: PluginManifest?,
    ): List<String> {
        val problems = mutableListOf<String>()
        if (candidate.schemaVersion == 0) {
            problems += "插件 ${candidate.id} 未声明 schemaVersion，兼容性未知"
        }
        if (installed != null && candidate.schemaVersion < installed.schemaVersion) {
            problems += "插件 ${candidate.id} 的 schemaVersion ${candidate.schemaVersion} 低于已装的 ${installed.schemaVersion}，不允许降级"
        }
        return problems
    }
}
