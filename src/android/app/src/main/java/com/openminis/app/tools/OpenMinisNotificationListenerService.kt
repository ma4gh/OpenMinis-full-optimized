package com.openminis.app.tools

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * 005 新 AI 工具：通知监听服务本体（OpenMinisNotificationListenerService）。
 *
 * 之前只有 manifest-snippet.txt 里有这个 service 的声明，类本身不存在，
 * 用户要求“没有就写上”。本文件就是该实现。
 *
 * 规则（与 005 README / manifest-snippet.txt 一致）：
 * - 只读通知：onNotificationPosted / onNotificationRemoved 里不自动回复、
 *   不自动清除通知。回复/清除是写操作，必须用户逐次确认。
 * - 通知内容是敏感数据（验证码、聊天记录都可能在里面）：只在用户明确
 *   问到时读，读完只把脱敏截断后的结果给模型（见 NotificationTool.redact），
 *   不要把原文写进持久日志或记忆。
 * - 用户必须在系统设置里手动开启通知使用权，应用自己开不了。
 *
 * 与原项目已有的 .offload.MinisNotificationListenerService 的区别：
 * - 那个 service 服务于 android-notification offload（send/list 流程，
 *   含 awaitPosted 锁存逻辑）；这个 service 专供 005 的 NotificationTool
 *   用，把 StatusBarNotification 转成 NotificationTool.NotificationItem。
 * - 两者并存，互不删除，manifest 里各有一条声明，类名不同，不冲突。
 *   注意：系统按组件分别记录授权，两个 service 各自要在设置里出现；
 *   实际授权以系统“通知使用权”列表为准，见 isEnabled()。
 *
 * 未核实点（未编译、未在真机验证）：
 * - Notification.EXTRA_TITLE / EXTRA_TEXT 的取值以官方文档为准，
 *   某些通知的 extras 可能为空，此时 title/text 为空串。
 */
class OpenMinisNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        connected = true
    }

    override fun onListenerDisconnected() {
        instance = null
        connected = false
        super.onListenerDisconnected()
    }

    // 只读：不自动回复、不自动清除。收到/移除时不做任何写操作。
    override fun onNotificationPosted(sbn: StatusBarNotification) {}

    override fun onNotificationRemoved(sbn: StatusBarNotification) {}

    companion object {
        private const val TAG = "OpenMinisNotifListener"

        @Volatile private var connected: Boolean = false
        @Volatile private var instance: OpenMinisNotificationListenerService? = null

        /** True once the system has bound our listener (implies access granted). */
        fun isConnected(): Boolean = connected

        /** Intent action for opening the Notification Access settings page. */
        const val SETTINGS_ACTION: String = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS

        /**
         * True if the user has granted Notification Access for THIS service
         * component. Reads Settings.Secure "enabled_notification_listeners"
         * and matches this service's exact ComponentName (not just the
         * package — the app has two listener services, see class doc).
         */
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ) ?: return false
            val mine = ComponentName(
                context,
                OpenMinisNotificationListenerService::class.java,
            ).flattenToString()
            return flat.split(':').any { it == mine }
        }

        /** NotificationTool 用的授权门：直接复用 isEnabled。 */
        fun accessGate(context: Context): NotificationTool.NotificationAccessGate =
            object : NotificationTool.NotificationAccessGate {
                override fun isListenerEnabled(): Boolean = isEnabled(context)
            }

        /**
         * 返回当前活跃通知的原始列表（StatusBarNotification 数组），
         * 未绑定或未授权时返回 null。与 .offload 服务的同名方法一致。
         */
        fun getActiveStatusBarNotifications(): Array<StatusBarNotification>? {
            return try {
                instance?.activeNotifications
            } catch (_: SecurityException) {
                null
            }
        }

        /**
         * 供 NotificationTool 调用的转换版：把活跃通知转成
         * NotificationTool.NotificationItem（packageName / title /
         * text / postedMs）。未绑定或未授权时返回空列表（不是 null，
         * 调用方不用再判空；是否开启用 isEnabled() 另行判断）。
         * title/text 取自 notification.extras 的 EXTRA_TITLE /
         * EXTRA_TEXT，缺失时为空串；时间取 sbn.postTime。
         */
        fun getActiveNotifications(): List<NotificationTool.NotificationItem> {
            val sbns = getActiveStatusBarNotifications() ?: return emptyList()
            return sbns.map { sbn -> toItem(sbn) }
        }

        /** 把一条 StatusBarNotification 转成 NotificationItem。 */
        fun toItem(sbn: StatusBarNotification): NotificationTool.NotificationItem {
            val extras = try {
                sbn.notification.extras
            } catch (_: Exception) {
                null
            }
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (title.isEmpty() && text.isEmpty()) {
                Log.d(TAG, "notification from ${sbn.packageName} has empty title/text")
            }
            return NotificationTool.NotificationItem(
                packageName = sbn.packageName,
                title = title,
                text = text,
                postedMs = sbn.postTime,
            )
        }
    }
}
