package com.openminis.app.plugin

import com.openminis.app.logging.AppLogger
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume

/**
 * [H4/H5] 宿主确认票据：插件/工具要做敏感操作时，先发一张票据给用户确认，
 * 用户点了确认票据才执行，模型不能自己填 confirm 绕过。
 *
 * 为什么之前是死代码：005 的写操作只认模型自己带的 `confirm=true`
 * （见 ToolExecutors005.requireConfirm 旧实现），PluginIsolation.ConsentToken
 * 也只认模型侧的 `userConfirmedThisCall` 布尔值——模型自己说“用户同意了”
 * 就算数，等于没有确认。新的规则：
 *
 * - 票据由宿主发（[ConfirmationTicketCenter.issue]），带唯一 id、过期时间、
 *   绑定键（工具 + 动作 + 目标/参数摘要），存在宿主内存里；
 * - 票据初始是 PENDING：模型就算从工具结果里抄到了票据 id 拿去重调，
 *   校验也不通过——只有用户在对话框里点了确认，票据才变成 APPROVED；
 * - APPROVED 的票据一次性使用（[validateAndConsume] 消费掉），过期、
 *   拒绝、Stop / 新消息打断都作废；重放、换目标、换参数都校验失败。
 * - 执行时只认票据，不认 `confirm` 布尔值（模型传 true 直接忽略）。
 *
 * 本文件是纯逻辑（+ StateFlow 供 UI 订阅），不做 IO、不碰 Android 框架，
 * 可在 JVM 单元测试里直接跑。UI 侧见 ChatScreen 的票据对话框
 * （复用 MinisAlertDialog），分发侧见 ChatViewModel.executeTool 的
 * 票据等待 + 宿主重调。
 */
object ConfirmationTicketCenter {

    private const val TAG = "ConfirmTicket"

    /** 票据默认有效期：用户有 5 分钟点确认，过期作废重发。 */
    const val DEFAULT_TTL_MS: Long = 5 * 60_000L

    /** 工具结果里带票据的标记键（执行器发出，分发侧识别）。 */
    const val KEY_NEEDS_CONFIRMATION = "needs_confirmation"
    const val KEY_TICKET_ID = "ticket_id"

    /** 模型传给工具的票据参数名（宿主重调时由宿主补进参数，模型只抄不造）。 */
    const val PARAM_TICKET = "confirmation_ticket"

    /** 用户在对话框里的决定。 */
    enum class Decision { APPROVED, DENIED }

    private enum class State { PENDING, APPROVED, DENIED, CONSUMED }

    /**
     * 一张票据。显示字段（toolName / action / target / risk）给对话框看；
     * 安全校验只认 [bindingKey]：工具 + 动作 + 目标/参数摘要，换一个字
     * 就对不上。票据 id 本身不携带任何授权语义——授权在宿主内存里的状态机。
     */
    data class ConfirmationTicket(
        val id: String,
        val toolName: String,
        val action: String,
        val target: String,
        val risk: String,
        val bindingKey: String,
        val createdAtMs: Long,
        val expiresAtMs: Long,
    ) {
        fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
    }

    private class Entry(
        val ticket: ConfirmationTicket,
        var state: State = State.PENDING,
        var waiter: CancellableContinuation<Decision>? = null,
    )

    private val lock = Any()
    private val entries = HashMap<String, Entry>()

    private val _pending = MutableStateFlow<Map<String, ConfirmationTicket>>(emptyMap())
    /** 待用户确认的票据（PENDING 才进），ChatScreen 的对话框订阅它。 */
    val pendingTickets: StateFlow<Map<String, ConfirmationTicket>> = _pending.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Wall clock；测试可替换。 */
    @Volatile
    internal var clock: () -> Long = { System.currentTimeMillis() }

    /**
     * 绑定键：工具 + 动作 + 目标（或参数摘要）。005 写操作用可读的目标
     * （包名 / 键名）；插件工具用参数 JSON 的 SHA-256 摘要（见
     * [pluginBindingKey]），这样模型拿票据 id 去调同一工具但换了参数，
     * 校验也会失败——票据只对宿主重调的那一次原样调用有效。
     */
    fun bindingKey(toolName: String, action: String, target: String): String =
        "$toolName|$action|$target"

    /** 插件工具的绑定键：目标是参数 JSON 的摘要，不是原文（原文可能很长）。 */
    fun pluginBindingKey(toolName: String, action: String, argsJson: String): String {
        val digest = runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(argsJson.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }.getOrNull() ?: argsJson.hashCode().toString()
        return "$toolName|$action|args-sha256:$digest"
    }

    /**
     * 去掉参数里的票据 id 再算绑定：宿主重调时参数里多了
     * `confirmation_ticket`，不去掉的话同一调用两次算出的摘要不一样，
     * 票据永远对不上。模型侧第一次调用本来就没有这个参数。
     */
    fun argsWithoutTicket(argsJson: String): String = runCatching {
        JSONObject(argsJson).remove(PARAM_TICKET).toString()
    }.getOrElse { argsJson }

    /**
     * 发一张票据（PENDING）。调用方是执行器：写操作第一次进来没有有效
     * 票据时发一张，随 `needs_confirmation` 结果一起还给分发侧，分发侧
     * 等用户决定。同一操作重复发会产生多张票据，各自独立、各自一次有效。
     */
    fun issue(
        toolName: String,
        action: String,
        target: String,
        risk: String,
        bindingKey: String? = null,
        ttlMs: Long = DEFAULT_TTL_MS,
        nowMs: Long = clock(),
    ): ConfirmationTicket {
        val ticket = ConfirmationTicket(
            id = UUID.randomUUID().toString(),
            toolName = toolName,
            action = action,
            target = target,
            risk = risk,
            bindingKey = bindingKey ?: bindingKey(toolName, action, target),
            createdAtMs = nowMs,
            expiresAtMs = nowMs + ttlMs,
        )
        synchronized(lock) {
            entries[ticket.id] = Entry(ticket)
            publishPendingLocked()
        }
        // 没人等它（无头运行）时也要过期作废，不一直挂在待确认里。
        scheduleExpiry(ticket.id, ttlMs)
        AppLogger.info(TAG, "[Ticket] issued ${ticket.id.take(8)} tool=$toolName action=$action")
        return ticket
    }

    /** 待确认的票据（对话框展示用）。 */
    fun pendingTicket(ticketId: String): ConfirmationTicket? = synchronized(lock) {
        entries[ticketId]?.takeIf { it.state == State.PENDING }?.ticket
    }

    /**
     * 等用户决定（分发侧在工具调用里挂起，复用 UserAskCenter.begin/wait
     * 的花样：卡片/对话框 + continuation，超时 / Stop / 新消息都按拒绝算）。
     * 票据已经终态时立即返回，不挂起。超时后票据自动拒绝并从待确认里消失。
     */
    suspend fun awaitDecision(ticketId: String): Decision {
        val entry = synchronized(lock) { entries[ticketId] }
            ?: return Decision.DENIED
        synchronized(lock) {
            when (entry.state) {
                State.APPROVED -> return Decision.APPROVED
                State.DENIED, State.CONSUMED -> return Decision.DENIED
                State.PENDING -> Unit
            }
            if (entry.ticket.isExpired(clock())) {
                entry.state = State.DENIED
                publishPendingLocked()
                return Decision.DENIED
            }
        }
        val decision = suspendCancellableCoroutine<Decision> { cont ->
            synchronized(lock) {
                // 挂起期间用户可能已经点了确认/拒绝。
                when (entry.state) {
                    State.APPROVED -> cont.resume(Decision.APPROVED)
                    State.DENIED, State.CONSUMED -> cont.resume(Decision.DENIED)
                    State.PENDING -> {
                        entry.waiter = cont
                        cont.invokeOnCancellation {
                            // Stop / 新消息打断：这次操作按拒绝算，票据作废。
                            deny(ticketId)
                        }
                    }
                }
            }
        }
        return decision
    }

    /**
     * 用户点了确认（只从 UI 调，模型调不到）：PENDING → APPROVED，
     * 唤醒等着的分发侧。APPROVED 还不是“已执行”——分发侧重调时
     * [validateAndConsume] 还要再验一次绑定键并消费掉。
     */
    fun approve(ticketId: String): Boolean = resolve(ticketId, State.APPROVED, Decision.APPROVED)

    /** 用户点了拒绝 / 关闭对话框：PENDING → DENIED，唤醒分发侧。 */
    fun deny(ticketId: String): Boolean = resolve(ticketId, State.DENIED, Decision.DENIED)

    private fun resolve(ticketId: String, state: State, decision: Decision): Boolean {
        val waiter: CancellableContinuation<Decision>?
        synchronized(lock) {
            val entry = entries[ticketId] ?: return false
            if (entry.state != State.PENDING) return false
            entry.state = state
            waiter = entry.waiter
            entry.waiter = null
            publishPendingLocked()
            // 过期票据不用留着等超时任务；已决的票据在消费/查询后清理。
            if (state == State.DENIED) entries.remove(ticketId)
        }
        AppLogger.info(TAG, "[Ticket] $decision ${ticketId.take(8)}")
        waiter?.resume(decision)
        return true
    }

    /**
     * 执行时校验并消费票据：只有 APPROVED、绑定键一致、未过期才放行，
     * 且一次有效——消费后重放返回 false。PENDING 的票据（用户还没点确认，
     * 模型自己抄 id 来调）直接拒绝。
     */
    fun validateAndConsume(
        ticketId: String,
        bindingKey: String,
        nowMs: Long = clock(),
    ): Boolean {
        synchronized(lock) {
            val entry = entries[ticketId] ?: return false
            if (entry.state != State.APPROVED) return false
            if (entry.ticket.bindingKey != bindingKey) return false
            if (entry.ticket.isExpired(nowMs)) {
                entries.remove(ticketId)
                return false
            }
            entry.state = State.CONSUMED
            entries.remove(ticketId)
            return true
        }
    }

    /** 过期未决的票据作废（启动 / 定时清理时调）。 */
    fun purgeExpired(nowMs: Long = clock()) {
        synchronized(lock) {
            val expired = entries.values
                .filter { it.state == State.PENDING && it.ticket.isExpired(nowMs) }
            for (entry in expired) {
                entry.state = State.DENIED
                entry.waiter?.resume(Decision.DENIED)
                entry.waiter = null
                entries.remove(entry.ticket.id)
            }
            if (expired.isNotEmpty()) publishPendingLocked()
        }
    }

    /** 测试用：清空全部票据与等待者。 */
    internal fun resetForTest() {
        synchronized(lock) {
            for (entry in entries.values) {
                entry.waiter?.resume(Decision.DENIED)
                entry.waiter = null
            }
            entries.clear()
            publishPendingLocked()
        }
    }

    private fun publishPendingLocked() {
        _pending.value = entries.values
            .filter { it.state == State.PENDING }
            .associateBy { it.ticket.id }
            .mapValues { it.value.ticket }
    }

    // -- 工具结果的票据标记（执行器发、分发侧认） --

    /** 需要用户确认时执行器返回的结果 JSON（ok=false，带票据 id 与操作说明）。 */
    fun needsConfirmationJson(ticket: ConfirmationTicket): String =
        JSONObject()
            .put("ok", false)
            .put(KEY_NEEDS_CONFIRMATION, true)
            .put(KEY_TICKET_ID, ticket.id)
            .put("tool", ticket.toolName)
            .put("action", ticket.action)
            .put("target", ticket.target)
            .put("risk", ticket.risk)
            .put(
                "error",
                "这个写操作需要你先确认：${ticket.action}（${ticket.target}）。" +
                    "确认票据已发给用户，等用户在对话框里点了确认才会执行；" +
                    "不要自己编票据、也不要催用户——没有确认就不要执行。",
            )
            .toString()

    /** 从工具结果里取出待确认的票据 id；不是票据结果返回 null。 */
    fun parseNeedsConfirmation(resultText: String?): String? {
        if (resultText.isNullOrBlank()) return null
        val obj = runCatching { JSONObject(resultText) }.getOrNull() ?: return null
        if (!obj.optBoolean(KEY_NEEDS_CONFIRMATION, false)) return null
        return obj.optString(KEY_TICKET_ID, "").ifBlank { null }
    }

    /** 后台超时任务：票据过期未决时自动拒绝（[awaitDecision] 的兜底）。 */
    internal fun scheduleExpiry(ticketId: String, delayMs: Long) {
        scope.launch {
            delay(delayMs)
            synchronized(lock) {
                val entry = entries[ticketId] ?: return@launch
                if (entry.state == State.PENDING) {
                    entry.state = State.DENIED
                    publishPendingLocked()
                    entries.remove(ticketId)
                    entry.waiter?.resume(Decision.DENIED)
                    entry.waiter = null
                }
            }
        }
    }
}
