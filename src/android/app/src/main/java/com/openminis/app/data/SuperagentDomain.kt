package com.openminis.app.data

/**
 * dsh-superagent 领域模型直接移植（006，docs/001-domain.md）。
 *
 * 来源：deepseek-ai/dsh-superagent-prototype，MIT，
 * https://github.com/deepseek-ai/dsh-superagent-prototype/blob/main/docs/001-domain.md
 * 只读网页核对，2026-12-05。研究原型，仅供参考，不是 DeepSeek
 * 官方产品、不是生产就绪代码。MIT 许可允许复制/修改，归属见
 * 006 根目录的 THIRD_PARTY_NOTICES.md。
 *
 * 移植方式：概念、定义、规则原文直译成 Kotlin，只改平台适配的部分。
 * TypeScript 代码没有照搬——dsh 的实现是服务端 TS，本文件是
 * Android Kotlin 的同义数据模型；概念名、状态名、规则原文保留。
 *
 * 原文概念表（001）：
 * - Source：事件流。一种 Source 是可复用的实现，一个实例是一份
 *   配置。保存自己的读位置和 bot 身份；丢弃自己的消息和监听范围
 *   外的 Trigger；把每个 Trigger 翻译成它所属的 Thread 和回复地址。
 * - Trigger：一条不可变事件，带 Source 自己的元数据（如 actor）。
 *   属于一个或多个 Thread。接受同一个 Trigger 两次只产生一个 Ticket。
 * - Thread：按时间顺序的 Trigger；一个 Thread 上同时最多跑一个 Eval。
 * - Policy：版本化的评估规则 + 每个 Source 的部分（谁能发起工作、
 *   名单如何同步、哪些 bot 能成为候选）。规则变更不撤销 Mandate，
 *   只把变更通知给受影响的 live Ticket。
 * - Eval：对一批 Trigger 的判断，分两层：gate（准入）和 assessment
 *   （研判）。不保存状态。输出一个 Decision。
 * - Mandate：一次接受授予的东西：Policy 版本、范围、强度、匹配的
 *   规则、发送者在该 Source 上的身份。不可变；范围变宽就要开新
 *   Ticket；只有人的 stop 能撤回它。
 * - Ticket：一个授权工作单元。只有 Eval 能创建它。状态 open → ended，
 *   人的消息能让它在同一 Mandate 下恢复。Ticket 自己定义状态，
 *   不跟随 Executor 的状态。
 * - Assignment：Ticket 和一个 Executor 实例的绑定。pending → running
 *   → ended；只有最终报告能从 Executor 一侧结束 Ticket。
 * - Subscription：Ticket 和 Thread 的多对多关系。匹配的 Trigger
 *   扇出给每个 live 的已订阅 Ticket，不检查发送者是谁；扇出只给
 *   上下文，不给授权。
 * - Channel：Thread 的写一侧；确认、回复、PR、已解决的 review
 *   都是写操作。
 *
 * 平台适配（只改了这些）：
 * - Source 的实现从 GitHub / 飞书改成手机端触发：user_chat（本会话）、
 *   scheduled（定时任务）、notification（通知）、sms、system_event。
 *   对应关系见 ProactiveGate.GateInput.source。
 * - Channel 的写操作从 GitHub 评论 / PR、飞书回复改成对话内回复；
 *   PR 相关规则（见 SuperagentExecution.DeliveryRequirements）在
 *   手机端指“改动”，不是真的 PR。
 * - 人（Person）不是领域概念：Trigger 只带 actor 标识；白名单是
 *   Source 的 Policy 的一部分。这一点原文如此，本文件照搬。
 */
object SuperagentDomain {

    /** Eval 的判决（001 Glossary）。 */
    enum class Decision { ACCEPT, STOP, IGNORE, UNAVAILABLE }

    /** Mandate / Eval 的强度（001 Glossary）。 */
    enum class Strength { EXPLICIT, INFERRED }

    /** Assignment 的状态（001 Glossary）。 */
    enum class AssignmentState { PENDING, RUNNING, ENDED }

    /** 报告的六种状态（001 Glossary，与 AttentionQueue.ReportKind 同义，
     *  这里保留原文名，供跨文件对照；新代码优先用 AttentionQueue 那一份）。 */
    enum class ReportKind { PROGRESS, WAITING, READY, BLOCKED, FAILED, DROPPED }

    /** 一条不可变事件。id 必须稳定：重复接受同一个 Trigger 只产生一个 Ticket。 */
    data class Trigger(
        val id: String,
        val source: String,
        val threadIds: List<String>,
        val actorId: String,
        val actorIsBot: Boolean = false,
        val addressedDirectly: Boolean = false,
        val text: String = "",
    )

    /** 一次接受授予的东西。不可变；范围变宽就要开新 Ticket。 */
    data class Mandate(
        val policyVersion: String,
        val scope: String,
        val strength: Strength,
        val matchedRules: List<String>,
        val senderId: String,
        val source: String,
    )

    /** 一个授权工作单元。状态由 Ticket 自己定义，不跟随 Executor。 */
    data class Ticket(
        val id: String,
        val mandate: Mandate,
        val channelIds: List<String>,
        val isOpen: Boolean = true,
        /** 人的 stop 撤回后为 true；为 true 的 Ticket 不再接收任何消息。 */
        val stoppedByPerson: Boolean = false,
    )

    /** Ticket 和一个 Executor 实例的绑定。 */
    data class Assignment(
        val id: String,
        val ticketId: String,
        val state: AssignmentState = AssignmentState.PENDING,
    )

    /**
     * 接受同一个 Trigger 两次只产生一个 Ticket：按 Trigger id 去重。
     * 返回 true 表示这是第一次接受（应新建 Ticket），false 表示重复。
     */
    fun shouldCreateTicket(triggerId: String, acceptedTriggerIds: Set<String>): Boolean =
        triggerId !in acceptedTriggerIds

    /**
     * 一个 Thread 上同时最多跑一个 Eval：已有 Eval 在跑时，新到的
     * Trigger 合并进下一批，不另开 Eval。
     */
    fun canStartEval(threadHasRunningEval: Boolean): Boolean = !threadHasRunningEval

    /**
     * 订阅扇出不给授权：订阅线程上的消息到达 Ticket 只作上下文，
     * 不改变 Mandate、不恢复已结束的 Ticket（除非是该 Ticket 自己的
     * 线程上人的消息，见 002 的恢复规则）。
     */
    fun fanOutGrantsAuthority(): Boolean = false

    /**
     * Policy 变更不撤销 Mandate：只把变更通知给受影响的 live Ticket。
     * 返回 true 表示该 Ticket 受本次变更影响、应收到通知。
     */
    fun isAffectedByPolicyChange(ticket: Ticket, changedRuleIds: Set<String>, modeChanged: Boolean): Boolean {
        if (modeChanged) return true
        return ticket.mandate.matchedRules.any { it in changedRuleIds }
    }
}
