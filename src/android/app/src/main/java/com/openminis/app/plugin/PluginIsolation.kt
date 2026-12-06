package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId

/**
 * 008 插件隔离：一个插件出错，不拖垮整个 Agent。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），docs/architecture.md
 * 的 Events 与 Turn flow，以及 AGENTS.md 的错误处理约定。
 * 原话要点（只读网页核对 2026-12-05）：
 * - "AgentLoop rolls back failed initialization"——AgentLoop
 *   会回滚失败的初始化；"shutdown cancels and awaits active
 *   work … before releasing resources"——关停时先取消并等
 *   在跑的工作，再释放资源。
 * - "Error handling: use typed, structured failures and
 *   localized, actionable reports. … Define handling ownership,
 *   containment, and failure guarantees; stop dependent work and
 *   visibly report untrusted state or unknown outcomes."
 *   ——用类型化、结构化的失败；明确处理归属、隔离范围、
 *   失败保证；停掉依赖它的工作，把不可信状态报出来。
 * - "Failed steps record missing tool results."——失败的步骤
 *   要把缺失的工具结果记下来，不要假装它成功了。
 *
 * 落到 OpenMinis 上（只改平台适配）：
 * - dsh 的隔离是进程/沙箱级的（sandbox 包、subprocess）；
 *   Android 上本块只做**逻辑级隔离**：每个插件的调用都
 *   包一层 try/catch + 预算 + 授权门，出错只隔离该插件。
 *   真正的进程隔离仍靠 1.15 已有的沙箱（proot），本块不
 *   另造沙箱。
 * - 超时不在本文件里计时：Android 上计时要靠协程
 *   withTimeout，调用方在宿主层做；本文件只做“预算值”
 *   的判断（调用次数、单次耗时上限由调用方传入实测值）。
 */
object PluginIsolation {

    /** 插件调用失败的种类（类型化失败，不用裸字符串）。 */
    enum class FailureKind {
        /** 插件代码抛异常 / 崩溃。 */
        CRASH,

        /** 单次调用耗时超过预算（调用方实测传入）。 */
        TIMEOUT,

        /** 权限没声明或没授予。 */
        PERMISSION_DENIED,

        /** 敏感操作没有本次用户确认。 */
        CONSENT_DENIED,

        /** 调用次数超过本轮预算。 */
        BUDGET_EXCEEDED,

        /** 触碰 AI 提供商敏感部分（禁区，见 PluginSafety.DENIED_PROVIDER_SURFACES）。 */
        PROVIDER_FORBIDDEN,

        /** 插件已被隔离（FAILED），不再接受调用。 */
        QUARANTINED,
    }

    /** 一次插件调用的结果。 */
    sealed class CallOutcome<out T> {
        /** 成功。 */
        data class Success<T>(val value: T) : CallOutcome<T>()

        /** 被拒绝：原因明确，调用方要告诉用户“为什么没做 + 去哪开”。 */
        data class Denied(val kind: FailureKind, val reason: String) : CallOutcome<Nothing>()

        /** 失败：插件已被隔离，原因在 message 里。 */
        data class Failed(
            val pluginId: PluginId,
            val kind: FailureKind,
            val message: String,
        ) : CallOutcome<Nothing>()
    }

    /** 本轮调用预算：一个插件在一轮对话里最多调几次、单次最多多少毫秒（由调用方实测传入）。 */
    data class CallBudget(
        val maxCallsPerTurn: Int = 10,
        val maxMillisPerCall: Long = 30_000L,
    )

    /** 本轮已用调用次数（调用方每轮新建一个，用完即弃）。 */
    class TurnBudget(private val budget: CallBudget = CallBudget()) {
        private var used: Int = 0

        /** 还能不能再调一次。 */
        fun canCall(): Boolean = used < budget.maxCallsPerTurn

        /** 记一次调用；超预算返回 false。 */
        fun take(): Boolean {
            if (!canCall()) return false
            used++
            return true
        }

        fun usedCalls(): Int = used
    }

    /**
     * 敏感操作的一次性确认凭证：调用方（宿主 UI）在用户
     * 点了“确认”之后发一张，插件凭它才能做敏感操作。
     * 凭证只对“这一个插件 + 这一次操作”有效，不可复用。
     *
     * [H4/H5] 旧的 `userConfirmedThisCall` 布尔值是死代码：模型自己
     * 填 true 就算“用户确认了”，等于没有确认。现在只认
     * [ConfirmationTicketCenter] 发的票据：[ticketId] 是宿主发的那张
     * 票据的 id，[bindingKey] 是它绑定的工具 + 动作 + 目标/参数摘要。
     * 校验走票据中心——票据必须是用户点了确认后的 APPROVED 状态，
     * 且一次性消费；PENDING（用户还没点）、过期、重放、换目标都拒绝。
     * `userConfirmedThisCall` 只保留字段兼容（旧调用点 / 旧测试），
     * 不再作为放行依据。
     */
    data class ConsentToken(
        val pluginId: PluginId,
        /** 操作名，例如 `notification.reply`、`file.delete`。 */
        val action: String,
        val userConfirmedThisCall: Boolean,
        val ticketId: String? = null,
        val bindingKey: String? = null,
    ) {
        fun covers(pluginId: PluginId, action: String): Boolean =
            this.pluginId == pluginId && this.action == action && userConfirmedThisCall
    }

    /**
     * 检查插件有没有声明某项权限：没声明就拒绝，**不要**
     * 静默放行。敏感数据（通知正文、短信、剪贴板、私密文件）
     * 必须声明了权限才读得到。
     */
    fun checkDeclaredPermission(
        manifestPermissions: List<String>,
        permission: String,
    ): CallOutcome<Unit> =
        if (permission in manifestPermissions) {
            CallOutcome.Success(Unit)
        } else {
            CallOutcome.Denied(
                FailureKind.PERMISSION_DENIED,
                "插件未声明权限：$permission",
            )
        }

    /**
     * 检查敏感操作有没有本次确认：没有确认票据就拒绝。
     *
     * [H4/H5] 只认宿主确认票据：token 必须带 [ConsentToken.ticketId]
     * 与 [ConsentToken.bindingKey]，且票据是用户确认后的 APPROVED 状态
     * （校验时一次性消费）。没有票据、票据还在 PENDING（用户没点确认）、
     * 过期、重放、插件/动作对不上——一律拒绝。旧的
     * `userConfirmedThisCall=true` 不再放行（模型自己填的不算数）。
     */
    fun checkConsent(token: ConsentToken?, pluginId: PluginId, action: String): CallOutcome<Unit> {
        val ticketId = token?.ticketId
        val bindingKey = token?.bindingKey
        if (token == null || ticketId.isNullOrBlank() || bindingKey.isNullOrBlank() ||
            token.pluginId != pluginId || token.action != action
        ) {
            return CallOutcome.Denied(
                FailureKind.CONSENT_DENIED,
                "敏感操作 $action 需要用户本次确认（宿主确认票据）",
            )
        }
        return if (ConfirmationTicketCenter.validateAndConsume(ticketId, bindingKey)) {
            CallOutcome.Success(Unit)
        } else {
            CallOutcome.Denied(
                FailureKind.CONSENT_DENIED,
                "敏感操作 $action 的确认票据无效、已用过或已过期，请重新确认",
            )
        }
    }

    /**
     * 禁区门：AI 提供商敏感部分（API Key / 账号 / 计费 /
     * 鉴权头 / 密钥存储）绝对不许插件碰。命中就拒绝，不跑
     * 动作、不读数据、不给确认机会——禁区没有“用户确认后
     * 放行”这一说。调用方收到 Denied 后要记一条日志（只记
     * 动作名和目标名，不记任何密钥内容），并告诉用户被拦了。
     *
     * @param action 操作名，例如 `provider.apiKey.read`。
     * @param target 目标名/路径/键名，例如 `apikey_<id>`、`Authorization`。
     */
    fun checkProviderBoundary(action: String, target: String? = null): CallOutcome<Unit> =
        if (PluginSafety.isForbiddenAction(action) ||
            (target != null && PluginSafety.touchesProviderSecrets(listOf(target)))
        ) {
            CallOutcome.Denied(
                FailureKind.PROVIDER_FORBIDDEN,
                "禁区：插件不许碰 AI 提供商敏感部分（action=$action" +
                    (if (target != null) " target=$target" else "") + "）",
            )
        } else {
            CallOutcome.Success(Unit)
        }

    /**
     * 带禁区门的插件调用：先过禁区门，再走 [runCall] 的隔离
     * 与预算。禁区命中时 block 一次都不跑。
     */
    fun <T> runGuardedCall(
        pluginId: PluginId,
        registry: PluginRegistry,
        turnBudget: TurnBudget,
        action: String,
        target: String? = null,
        block: () -> T,
    ): CallOutcome<T> {
        val boundary = checkProviderBoundary(action, target)
        if (boundary is CallOutcome.Denied) return boundary
        return runCall(pluginId, registry, turnBudget, block)
    }

    /**
     * 跑一次插件调用（带隔离）。
     *
     * 规则：
     * - 插件已被隔离（registry 里 FAILED）时直接拒绝，不再调它。
     * - 本轮预算用完直接拒绝，不调它。
     * - 插件抛任何异常都接住，转成 Failed，并把插件记进
     *   注册表的失败表（quarantine），其它插件不受影响。
     * - 失败时返回“缺失的工具结果”语义：调用方要把这次失败
     *   记进会话（告诉模型“这个工具没出结果”），不要假装成功。
     *
     * @param block 插件真正的动作（宿主实现，同步）。
     */
    fun <T> runCall(
        pluginId: PluginId,
        registry: PluginRegistry,
        turnBudget: TurnBudget,
        block: () -> T,
    ): CallOutcome<T> {
        if (registry.failedReason(pluginId) != null) {
            return CallOutcome.Failed(pluginId, FailureKind.QUARANTINED, "插件已被隔离：${registry.failedReason(pluginId)}")
        }
        if (!turnBudget.take()) {
            return CallOutcome.Denied(FailureKind.BUDGET_EXCEEDED, "插件 $pluginId 本轮调用次数已用完")
        }
        return try {
            CallOutcome.Success(block())
        } catch (e: Exception) {
            registry.markFailed(pluginId, e.message ?: e.javaClass.simpleName)
            CallOutcome.Failed(pluginId, FailureKind.CRASH, "插件 $pluginId 出错已隔离：${e.message ?: e.javaClass.simpleName}")
        }
    }
}
