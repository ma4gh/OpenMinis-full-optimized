package com.openminis.app.tools

/**
 * 005 新 AI 工具：应用管理（AppManagerTool）。
 *
 * 背景：agent 要能回答“装了哪些应用”、按名字找应用、帮用户打开
 * 某个应用、清某个应用的缓存。Android 无 root 可做这些事，但必须
 * 经过 PackageManager，且列出全部应用需要 QUERY_ALL_PACKAGES 权限。
 *
 * 规则：
 * - 本文件是纯逻辑：过滤、排序、以及调用方要实现的接口定义。
 *   不直接调 PackageManager，不依赖 Android 框架，可 JVM 单元测试。
 * - filterApps：query 为空/空白时返回全部；否则按应用名或包名
 *   子串匹配（忽略大小写）；结果按“用户应用在前、系统应用在后，
 *   各自按 label 字母序（忽略大小写）”排序。
 * - launch / clearCache 只返回是否成功，不抛异常；失败原因由
 *   实现方记日志，不由本文件猜。
 *
 * 风险：
 * - QUERY_ALL_PACKAGES 是受限权限：Play 上架的应用无正当理由
 *   会被拒；只在确实需要“列出全部应用”时才声明，否则改用
 *   <queries> 声明目标包名（见 manifest-snippet.txt 注释）。
 * - clearCache 只能清“缓存”，清不掉数据；不要向用户承诺清数据。
 * - 启动应用可能跳到前台，打断用户当前操作：agent 调用 launch
 *   前应先向用户确认（ToolDef 里 requiresUserConsent = true）。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - PackageManager 的具体调用（queryIntentActivities /
 *   getInstalledApplications 的 flag、API 33+ 的变化）未核实，
 *   本文件故意不写实现；README 给的是伪代码，接入时以官方文档
 *   与仓库实际 minSdk/targetSdk 为准。
 * - 系统应用判定（isSystem）以调用方传入为准，本文件不判断。
 */
object AppManagerTool {

    /** 一个已安装应用。lastUsedMs 为 0 表示未知/未提供。 */
    data class InstalledApp(
        val packageName: String,
        val label: String,
        val versionName: String? = null,
        val isSystem: Boolean = false,
        val lastUsedMs: Long = 0L,
    )

    /**
     * 调用方用 PackageManager 实现的数据源。本文件只定义接口，
     * 不提供实现。
     */
    interface AppSource {
        /** 列出已安装应用；失败返回空列表，不抛异常。 */
        fun listInstalled(): List<InstalledApp>

        /** 启动应用。返回 false 表示启动失败（如应用不存在/被禁）。 */
        fun launch(packageName: String): Boolean

        /** 清除应用缓存。返回 false 表示清除失败或不支持。 */
        fun clearCache(packageName: String): Boolean
    }

    /**
     * 按 query 过滤并排序。
     *
     * @param apps 未过滤的应用列表（调用方从 AppSource 拿到）。
     * @param query 搜索词；空/空白表示不过滤。匹配 label 或
     *   packageName 的子串，忽略大小写。
     */
    fun filterApps(apps: List<InstalledApp>, query: String): List<InstalledApp> {
        val q = query.trim()
        val filtered = if (q.isEmpty()) {
            apps
        } else {
            apps.filter { app ->
                app.label.contains(q, ignoreCase = true) ||
                    app.packageName.contains(q, ignoreCase = true)
            }
        }
        return filtered.sortedWith(
            compareBy<InstalledApp> { it.isSystem }
                .thenBy { it.label.lowercase() }
                .thenBy { it.packageName.lowercase() },
        )
    }

    /** 按包名精确查找一个应用，未找到返回 null。 */
    fun findByPackage(apps: List<InstalledApp>, packageName: String): InstalledApp? =
        apps.firstOrNull { it.packageName == packageName }
}
