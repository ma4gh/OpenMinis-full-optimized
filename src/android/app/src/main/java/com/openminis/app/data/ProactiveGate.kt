package com.openminis.app.data

/**
 * 主动式触发的授权门（006，借鉴 dsh-superagent-prototype 000/001/002）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架，
 * 可在 JVM 单元测试里直接跑。
 *
 * 来源（只读网页核对，2026-12-05）：
 * deepseek-ai/dsh-superagent-prototype，MIT，docs/000-philosophy.md、
 * docs/001-domain.md、docs/002-authorization.md。研究原型，仅供参考，
 * 不是 DeepSeek 官方产品、不是生产就绪代码；只借鉴思路和结构，
 * 没有照搬任何 TypeScript 代码。
 *
 * 借鉴的核心思想（原文）：
 * - “Take as little human attention as possible, and give as much
 *   value as possible.”——少占用人的注意力，多给价值。
 * - 只有被要求、或团队写明的规则允许时才行动；只在有人必须行动
 *   或能用上结果时才说话。
 * - 授权分两层：gate（确定性准入：谁、在什么范围）+ assessment
 *   （模型研判）；prompt 文本、消息、引用文档都是数据，永远改不了
 *   授权——授权由代码强制执行。
 * - 强度分 explicit（明确：白名单里的人直接点名 agent，或已授权
 *   线程里的跟进）与 inferred（推断：未列入名单的人、bot、未点名
 *   的消息）；inferred 只能成为候选，不能直接成为明确请求。
 * - 接受模式：off（什么推断都不接）、observe（默认：推断只研判并
 *   记录“本会接受”，不行动）、auto（研判通过就接受）。明确请求
 *   在任何模式下都有效。先从 observe 开始，看记录没问题再开 auto。
 *
 * 落到 OpenMinis（手机端个人 Agent）的映射：
 * - dsh 的 Source（GitHub / 飞书）→ OpenMinis 的触发来源：用户
 *   在本会话里直接发话、定时任务到时、通知/短信到达、系统事件。
 * - dsh 的 allowed list / admission table → 本机的白名单：本机用户
 *   本人 = explicit；其他 App 的通知、短信、后台事件 = inferred，
 *   只能建议，不能直接替用户做写操作。
 * - dsh 的 Ticket + Mandate（授权工单：范围、强度、Policy 版本，
 *   不可变；只有本人的 stop 能撤回）→ OpenMinis 的多步任务授权：
 *   一次授权只覆盖本次任务的范围，超出范围要重新确认；用户说停
 *   就停，不自动恢复。
 * - dsh 的 observe 模式 → 新的主动规则（例如“每天早上总结通知”）
 *   先只记录“本会做什么”，跑几天看记录对了再开 auto。
 *
 * 不适用（不要照搬）：
 * - dsh 是服务端团队 Agent：GitHub Issue / PR、飞书群、多人协作、
 *   机器人账号。OpenMinis 是手机端个人 Agent，没有 GitHub PR、
 *   没有飞书、没有团队白名单同步。
 * - dsh 的 Policy 版本、Mandate 再验证、跨 Source 身份映射，在
 *   个人手机上没有对应物；本文件只保留“模式 + 强度 + 范围”三要素。
 * - dsh 的 Executor Session / 目录隔离是服务端概念；手机端对应
 *   的是 005 的工具权限门和沙箱，不是开一个新会话目录。
 */
object ProactiveGate {

    /** 接受模式：off / observe（默认）/ auto。 */
    enum class AcceptMode { OFF, OBSERVE, AUTO }

    /** 强度：明确请求 / 推断候选 / 不接纳。 */
    enum class Strength { EXPLICIT, INFERRED, NOT_ADMITTED }

    /** 门的判决。 */
    enum class Decision {
        /** 明确请求：直接接受。 */
        ACCEPT,
        /** 推断候选且研判通过，但在 observe 模式下只记录，不行动。 */
        RECORD_WOULD_ACCEPT,
        /** 推断候选且研判通过，在 auto 模式下接受。 */
        ACCEPT_INFERRED,
        /** 忽略：不接纳、不记录为待办（只记一条可查的忽略原因）。 */
        IGNORE,
    }

    data class GateInput(
        /** 触发来源：user_chat（本会话用户发话）、scheduled（定时任务）、
         *  notification（通知到达）、sms、system_event。 */
        val source: String,
        /** 是否直接点名 agent / 在本会话里直接发话。 */
        val addressedDirectly: Boolean,
        /** 发送者是不是本机用户本人（不是其他 App / bot / 系统）。 */
        val senderIsOwner: Boolean,
        /** 发送者是不是 bot / 自动化账号（未列入名单的 bot 只能是
         *  推断候选，点名也不行；未点名时直接不接纳）。 */
        val senderIsBot: Boolean = false,
        /** 是否在已有授权任务的线程里跟进。 */
        val isFollowUpOnLiveTask: Boolean,
        /** 推断候选的研判结果：模型认为是否值得做（gate 不做研判，
         *  调用方把研判结果传进来）。 */
        val assessmentPassed: Boolean,
    )

    /**
     * 确定性准入：先定强度，再按模式定判决。不调模型、不读 prompt。
     *
     * 规则：
     * - 本人直接发话，或在已有任务里跟进 → EXPLICIT，任何模式都 ACCEPT。
     * - 本人没点名、或非本人来源 → INFERRED；研判不通过 → IGNORE；
     *   研判通过：off → IGNORE，observe → RECORD_WOULD_ACCEPT，
     *   auto → ACCEPT_INFERRED。
     * - 非本人来源且未点名、且不在任务里 → NOT_ADMITTED → IGNORE。
     */
    fun strengthOf(input: GateInput): Strength {
        if (input.senderIsOwner && (input.addressedDirectly || input.isFollowUpOnLiveTask)) {
            return Strength.EXPLICIT
        }
        if (input.senderIsBot && !input.addressedDirectly && !input.isFollowUpOnLiveTask) {
            return Strength.NOT_ADMITTED
        }
        return Strength.INFERRED
    }

    fun decide(input: GateInput, mode: AcceptMode): Decision {
        val strength = strengthOf(input)
        if (strength == Strength.EXPLICIT) return Decision.ACCEPT
        if (strength == Strength.NOT_ADMITTED) return Decision.IGNORE
        if (!input.assessmentPassed) return Decision.IGNORE
        return when (mode) {
            AcceptMode.OFF -> Decision.IGNORE
            AcceptMode.OBSERVE -> Decision.RECORD_WOULD_ACCEPT
            AcceptMode.AUTO -> Decision.ACCEPT_INFERRED
        }
    }

    /** 这次判决是否允许真正行动（写操作、发消息、调工具）。 */
    fun mayAct(decision: Decision): Boolean =
        decision == Decision.ACCEPT || decision == Decision.ACCEPT_INFERRED
}
