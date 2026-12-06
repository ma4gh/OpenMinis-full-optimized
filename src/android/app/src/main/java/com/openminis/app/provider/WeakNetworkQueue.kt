package com.openminis.app.provider

/**
 * 弱网离线队列（2026-12-06 用户要求：弱网 / VPN / 切换
 * WiFi 到流量时，请求不要直接丢，排队等网络恢复再发）。
 *
 * 模型：纯内存有界队列，先进先出。
 * - 离线时 [enqueue] 收下消息（最多 [MAX_QUEUE] 条，超了
 *   拒绝并让调用方告诉用户“队列满了”，不要无限排队）。
 * - 网络恢复后，调用方在下一次发送前调 [takeAll] 把排队的
 *   消息按顺序发出去（ChatViewModel.sendMessage 的入口做）。
 * - 在线状态由 MinisApp 从 NetworkMonitor.status 同步进来
 *   （[setOnline]）；默认在线（fail-open：没同步之前行为
 *   与原来一致，不会误拦正常发送）。
 * - 进程重启即清空：离线消息不落盘，重启后不补发（避免
 *   用户第二天打开手机收到一堆过时的自动发送）。
 *
 * 本类不做网络判断、不做发送，只做“存 + 取”；判断与发送
 * 都在调用方（ChatViewModel / MinisApp）。
 */
object WeakNetworkQueue {

    /** 队列上限（条）。 */
    const val MAX_QUEUE = 5

    /** 排队的一条消息。 */
    data class QueuedSend(
        val text: String,
        val enqueuedAtMs: Long = System.currentTimeMillis(),
    )

    /** 当前是否在线（MinisApp 从 NetworkMonitor.status 同步）。 */
    @Volatile
    var isOnline: Boolean = true
        private set

    fun setOnline(online: Boolean) {
        isOnline = online
    }

    private val queue = ArrayDeque<QueuedSend>()

    /** 队列里还有几条。 */
    val size: Int
        get() = synchronized(queue) { queue.size }

    /**
     * 入队：满了返回 false（调用方要告诉用户队列满了）。
     * 空文本不入队。
     */
    fun enqueue(text: String): Boolean {
        if (text.isBlank()) return false
        return synchronized(queue) {
            if (queue.size >= MAX_QUEUE) false else {
                queue.addLast(QueuedSend(text))
                true
            }
        }
    }

    /** 取出全部排队消息（按入队顺序），并清空队列。 */
    fun takeAll(): List<QueuedSend> = synchronized(queue) {
        val all = queue.toList()
        queue.clear()
        all
    }

    /** 清空（测试 / 退出会话用）。 */
    fun clear() = synchronized(queue) { queue.clear() }
}
