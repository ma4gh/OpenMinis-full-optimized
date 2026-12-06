package com.openminis.app.tools

/**
 * 005 新 AI 工具：通知读取（NotificationTool）。
 *
 * 背景：agent 要能回答“刚才谁发了消息”“微信有没有新通知”，
 * 需要读通知。Android 上这只能走 NotificationListenerService，
 * 且用户必须在系统设置里手动开启通知使用权，应用自己开不了。
 *
 * 规则：
 * - 本文件是纯逻辑：过滤、脱敏截断、授权状态判断。不直接调
 *   NotificationListenerService，不依赖 Android 框架，可 JVM
 *   单元测试。
 * - filterNotifications：packageFilter 为空表示不过滤包名；
 *   keyword 为空表示不过滤关键词（匹配 title 或 text，忽略大小写）；
 *   maxAgeMs <= 0 表示不过滤时间；否则只保留 postedMs 在
 *   [nowMs - maxAgeMs, nowMs] 内的通知；结果按 postedMs 倒序
 *   （最新在前）。
 * - redact：把 title/text 截断到上限（默认 200 字符），超长部分
 *   用 "…" 代替，避免把整条长通知原文塞进模型上下文。
 * - NotificationListenerService 本体只读通知，不自动回复、不自动
 *   清除通知。回复/清除是写操作，必须用户逐次确认，见 README。
 *
 * 风险：
 * - 通知内容是敏感数据（验证码、聊天记录都可能在里面）：只在
 *   用户明确问到时读，读完只把脱敏截断后的结果给模型，不要把
 *   原文写进持久日志或记忆。
 * - 未开启通知使用权时返回 NotEnabled，并引导用户去系统设置，
 *   不要反复弹窗索要。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - 动作常量 "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"
 *   是 Android 公开的设置页 action，但本文件未在真机验证跳转结果。
 * - NotificationListenerService 的本体实现、manifest 注册方式
 *   未在本文件写，片段见 005 根目录 manifest-snippet.txt，接入
 *   时以官方文档为准。
 */
object NotificationTool {

    /** 跳转到系统“通知使用权”设置页的 Intent action。 */
    const val NOTIFICATION_LISTENER_SETTINGS_ACTION =
        "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"

    /** 通知标题/正文脱敏截断的默认上限（字符数）。 */
    const val DEFAULT_REDACT_MAX_CHARS = 200

    /** 一条通知的纯数据表示（Service 层把 StatusBarNotification 转成它）。 */
    data class NotificationItem(
        val packageName: String,
        val title: String,
        val text: String,
        val postedMs: Long,
    )

    /**
     * 调用方实现的授权门：通知监听服务是否已在系统设置里开启。
     * 实现方式是查 NotificationManagerCompat.getEnabledListenerPackages，
     * 不要在本文件里写，见 README 伪代码。
     */
    interface NotificationAccessGate {
        fun isListenerEnabled(): Boolean
    }

    /** 读通知的前置检查结果。 */
    sealed class GateResult {
        /** 已开启，可以读。 */
        object Enabled : GateResult()

        /** 未开启。settingsAction 是引导用户去设置的 Intent action。 */
        data class NotEnabled(
            val settingsAction: String = NOTIFICATION_LISTENER_SETTINGS_ACTION,
        ) : GateResult()
    }

    /** 查一次授权状态：开启返回 Enabled，否则返回 NotEnabled。 */
    fun checkAccess(gate: NotificationAccessGate): GateResult =
        if (gate.isListenerEnabled()) GateResult.Enabled
        else GateResult.NotEnabled()

    /**
     * 过滤通知列表。
     *
     * @param items 未过滤的通知（Service 层提供）。
     * @param packageFilter 只保留该包名的通知；空/空白不过滤。
     * @param keyword 只保留标题或正文含该关键词的通知；空/空白不过滤。
     * @param maxAgeMs 只保留最近 maxAgeMs 毫秒内的通知；<= 0 不过滤时间。
     * @param nowMs 当前时间（毫秒），由调用方传入，便于测试。
     */
    fun filterNotifications(
        items: List<NotificationItem>,
        packageFilter: String? = null,
        keyword: String? = null,
        maxAgeMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): List<NotificationItem> {
        val pkg = packageFilter?.trim().orEmpty()
        val kw = keyword?.trim().orEmpty()
        val minPostedMs = if (maxAgeMs > 0) nowMs - maxAgeMs else Long.MIN_VALUE
        return items
            .filter { item ->
                (pkg.isEmpty() || item.packageName == pkg) &&
                    (kw.isEmpty() ||
                        item.title.contains(kw, ignoreCase = true) ||
                        item.text.contains(kw, ignoreCase = true)) &&
                    item.postedMs >= minPostedMs &&
                    item.postedMs <= nowMs
            }
            .sortedByDescending { it.postedMs }
    }

    /**
     * 脱敏截断一条通知：标题与正文超过 maxChars 字符时截断并加 "…"。
     * 不改包名与时间。
     */
    fun redact(
        item: NotificationItem,
        maxChars: Int = DEFAULT_REDACT_MAX_CHARS,
    ): NotificationItem {
        val limit = maxChars.coerceAtLeast(0)
        return item.copy(
            title = truncate(item.title, limit),
            text = truncate(item.text, limit),
        )
    }

    private fun truncate(text: String, limit: Int): String {
        if (text.length <= limit) return text
        if (limit == 0) return ""
        return text.take(limit) + "…"
    }
}
