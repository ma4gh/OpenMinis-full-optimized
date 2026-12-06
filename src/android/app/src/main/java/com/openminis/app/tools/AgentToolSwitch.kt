package com.openminis.app.tools

import android.content.Context

/**
 * [T-tools-granular-switches] Per-tool switches for the agent's optional
 * capabilities, surfaced as Settings › Agent Runtime › Agent Tools.
 *
 * Port of iOS `AgentToolSwitch` (Views/Settings/ToolsSettingsView.swift). The
 * key strings are deliberately byte-identical to iOS so a future settings sync
 * carries a user's choice across platforms unchanged.
 *
 * The gate lives HERE, at the read, rather than only in the UI: the tool
 * schema builder, the loop's dispatcher and the CLI offload bridges all call
 * [isToolEnabled], so a stored `true` cannot re-enable a capability through a
 * path that skipped the settings screen.
 */
enum class AgentToolSwitch(val key: String, val defaultValue: Boolean) {
    /** browser_use — mature, on by default. */
    BROWSER("agent.tools.browser.enabled", true),

    /** delegate_task + agent_status — still maturing, but on by default on
     *  Android because delegation already shipped here under its own switch
     *  (see [migrateLegacyIfNeeded]); flipping the default would silently
     *  disable a feature existing users have. */
    AGENTS("agent.tools.agents.enabled", true),

    /** [T-port-user-ask] user_ask - on by default, as on iOS (UserAskSettings.defaultEnabled). */
    USER_ASK(com.openminis.app.agent.userask.UserAskSettingsSpec.ENABLED_KEY, com.openminis.app.agent.userask.UserAskSettingsSpec.DEFAULT_ENABLED),

    // ─── 005 新工具（新路注册表）───
    // 一个工具一个开关，不重复、不留空壳。写操作另有宿主确认票据门（见 ToolExecutors005），
    // 开关只决定工具进不进模型可见的注册表。

    /** app_manager — 应用管理（列出/打开/清缓存指引），默认开。 */
    APP_MANAGER("agent.tools.app_manager.enabled", true),

    /** read_notifications — 读通知（需系统通知使用权授权），默认开。 */
    NOTIFICATIONS("agent.tools.read_notifications.enabled", true),

    /** clipboard — 剪贴板读写（读仅限前台），默认开。 */
    CLIPBOARD("agent.tools.clipboard.enabled", true),

    /** query_media — 查媒体库，默认开。 */
    MEDIA("agent.tools.query_media.enabled", true),

    /** system_settings — 读系统状态 / 写亮度音量勿扰，默认开。 */
    SYSTEM_SETTINGS("agent.tools.system_settings.enabled", true),

    /** 008 插件工具 — 插件贡献的工具（<插件 id>.<工具名>），默认开。
     *  注意：这只是“插件工具进不进注册表”的总开关；单个插件的
     *  启用/禁用在 PluginRegistry 里（用户自装插件默认禁用），
     *  两层都要开，工具才对模型可见。 */
    PLUGINS("agent.tools.plugins.enabled", true),
    ;

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(key, defaultValue)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(key, enabled).apply()
    }

    companion object {
        const val PREFS = "agent_settings"

        internal fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** The switch governing a tool name; null = always available. */
        fun governing(toolName: String): AgentToolSwitch? = when (toolName) {
            "browser_use" -> BROWSER
            // [T-sub-agents-v1] The renamed tool plus the two names
            // shipped builds wrote, so the switch still governs a
            // replayed call from an older transcript.
            "subagent_task", "delegate_task", "agent_status" -> AGENTS
            com.openminis.app.agent.userask.UserAskPromptText.TOOL_NAME -> USER_ASK
            "app_manager" -> APP_MANAGER
            "read_notifications" -> NOTIFICATIONS
            "clipboard" -> CLIPBOARD
            "query_media" -> MEDIA
            "system_settings" -> SYSTEM_SETTINGS
            // 008 插件工具：模型可见名永远是 "<插件 id>.<工具名>"，含点。
            else -> if (toolName.contains('.')) PLUGINS else null
        }

        fun isToolEnabled(context: Context, toolName: String): Boolean =
            governing(toolName)?.isEnabled(context) ?: true

        // ---------------------------------------------------------------- migration

        private const val MIGRATION_KEY = "agent.tools.granular.v1.migrated"

        /**
         * Carry the pre-split choice forward, once.
         *
         * Android shipped delegation behind `AgentSettings.KEY_ENABLED`
         * ("agent.helpers.enabled"). That key is now one of two, so a user who
         * had explicitly turned delegation OFF must not silently get it back
         * when the new switch reads its own default. Only an explicitly stored
         * value migrates — an untouched install writes nothing and takes the
         * defaults.
         *
         * browser_use had no switch before and is on by default, so there is
         * nothing to carry over for it.
         */
        fun migrateLegacyIfNeeded(context: Context) {
            val p = prefs(context)
            if (p.getBoolean(MIGRATION_KEY, false)) return
            p.edit().putBoolean(MIGRATION_KEY, true).apply()
            // Never clobber a value the user already set on the new key.
            if (p.contains(AGENTS.key)) return
            if (p.contains(com.openminis.app.agent.jobs.AgentSettings.KEY_ENABLED)) {
                val legacy = p.getBoolean(
                    com.openminis.app.agent.jobs.AgentSettings.KEY_ENABLED, true,
                )
                p.edit().putBoolean(AGENTS.key, legacy).apply()
            }
        }
    }
}
