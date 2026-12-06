package com.openminis.app.data

/**
 * dsh-superagent 执行规则直接移植（006，docs/003-execution.md）。
 *
 * 来源：deepseek-ai/dsh-superagent-prototype，MIT，
 * https://github.com/deepseek-ai/dsh-superagent-prototype/blob/main/docs/003-execution.md
 * 只读网页核对，2026-12-05。研究原型，仅供参考。MIT 许可允许
 * 复制/修改，归属见 006 根目录的 THIRD_PARTY_NOTICES.md。
 *
 * 移植方式：工单阶段表、后台工作上限、重试、重启恢复、Outbox
 * 幂等、交付要求，原文直译成 Kotlin，只改平台适配的部分。
 *
 * 原文工单阶段表（003 Ticket stages），从上到下第一行匹配者胜，
 * 照搬——person 阶段意味着没有人工输入就无法继续：
 * - person / delivery：向 Executor 投递 Input 失败；2 秒后重试，
 *   然后延迟翻倍、最多 1 分钟。
 * - person / answer：有一个 Attention（等人的问题）。
 * - person / review：最新报告是 ready。
 * - person / blocked, failed：最新报告是 blocked 或 failed，且
 *   此后没有人的消息到达。
 * - working / queued：没有 Assignment，或 Assignment 待启动。
 * - idle：最新报告是 waiting，或 Assignment 已结束。
 * - working：其余情况。
 * （本文件的 stageOf 与 AttentionQueue.stageOf 同义；新代码优先
 *  用 AttentionQueue 那一份，本文件保留原文的投递失败行。）
 *
 * 原文后台工作与名额（003），照搬数字：
 * - 每轮结束后，后台工作最多 30 分钟完成；到限后 shell 任务被杀，
 *   Ticket 报 waiting，报告里写最后的话和哪些任务被杀。
 * - 交给人之后（ready 报告或一个问题之后）立即释放名额；子代理
 *   停止，shell 任务（如供评审的服务器）可继续到 Assignment 结束。
 * - 并发上限之外多留一个名额给人的消息或状态请求；新工作不能
 *   挡住人继续已有的 Ticket。
 *
 * 原文失败与恢复（003），照搬：
 * - 模型供应商或网络的瞬时失败（HTTP 408 / 429 / 5xx、连接被拒 /
 *   重置 / 超时）先重试 3 次，退避时间递增；启动失败重跑，prepare
 *   命令失败不重试。
 * - 重启后新 Assignment 带恢复提示：先检查目录、git 历史和 GitHub，
 *   再重复任何对外动作。手机端改成：先检查工作区和历史，再重复
 *   任何对外动作（见 [RECOVERY_NOTE]）。
 * - “先存下来，再去做”：决定之后要做的事（转交、投递、启动）
 *   先存入存储再执行；投递失败 2 秒后重试，延迟翻倍、最多 1 分钟；
 *   同一种工作连续失败 3 次才报系统问题。
 * - Outbox 幂等：用 message id 作幂等键重试，不重复发消息。
 *   永久失败（gone）只在投递永久不可能时返回；其余失败抛异常
 *   走重试。
 *
 * 原文交付要求（003 Merging），照搬阈值、改平台：
 * - 默认只对 Ticket 自己的 PR、在就绪、所需审批齐全、增删合计
 *   少于 200 行时才自动合并；推下一个版本前先撤回自动合并。
 * - 手机端没有 PR：这里的“合并”指“把本次改动应用到用户可见的
 *   地方”，阈值 200 行保留；没有审批流程时，改动必须由人确认。
 */
object SuperagentExecution {

    /** 后台工作每轮结束后的最长完成时间：30 分钟（原文）。 */
    const val BACKGROUND_WORK_LIMIT_MS = 30L * 60L * 1000L

    /** 投递失败的首次重试延迟：2 秒（原文），之后翻倍、最多 1 分钟。 */
    const val DELIVERY_RETRY_FIRST_DELAY_MS = 2_000L
    const val DELIVERY_RETRY_MAX_DELAY_MS = 60_000L

    /** 瞬时失败（408 / 429 / 5xx / 网络）的重试次数：3 次（原文）。 */
    const val TRANSIENT_FAILURE_RETRIES = 3

    /** 同一种工作连续失败几次才报系统问题：3 次（原文）。 */
    const val CONSECUTIVE_FAILURES_FOR_SYSTEM_PROBLEM = 3

    /** 自动应用改动的行数阈值：增删合计少于 200 行（原文，PR 场景改成改动场景）。 */
    const val AUTO_APPLY_LINE_THRESHOLD = 200

    /** 重启恢复提示（原文直译，只把目录/git/PR 改成手机端的工作区/历史/对话）。 */
    const val RECOVERY_NOTE =
        "Check the workspace and history before repeating any outside action."

    /** 交付要求：只有自己的改动、已就绪、增删合计 < 200 行时才可自动应用。 */
    data class DeliveryRequirements(
        val isOwnChange: Boolean,
        val isReady: Boolean,
        val additionsPlusDeletions: Int,
        val approvalsCoverHead: Boolean = true,
    ) {
        fun mayAutoApply(): Boolean =
            isOwnChange && isReady && approvalsCoverHead &&
                additionsPlusDeletions < AUTO_APPLY_LINE_THRESHOLD
    }

    /** 投递失败的重试延迟：第 n 次（从 0 起）延迟毫秒，翻倍、封顶 1 分钟。 */
    fun deliveryRetryDelayMs(attemptIndex: Int): Long {
        var delay = DELIVERY_RETRY_FIRST_DELAY_MS
        repeat(attemptIndex) { delay = (delay * 2).coerceAtMost(DELIVERY_RETRY_MAX_DELAY_MS) }
        return delay
    }

    /** 瞬时失败是否值得重试（408 / 429 / 5xx / 网络超时或连接失败）。 */
    fun isTransientFailure(httpStatus: Int?, isNetworkError: Boolean): Boolean {
        if (isNetworkError) return true
        return httpStatus == 408 || httpStatus == 429 || (httpStatus != null && httpStatus in 500..599)
    }

    /** Outbox 幂等：用 message id 作幂等键；gone 只在永久不可能时返回。 */
    enum class SendOutcome { SENT, GONE, RETRYABLE }

    fun classifySendFailure(isPermanentlyImpossible: Boolean): SendOutcome =
        if (isPermanentlyImpossible) SendOutcome.GONE else SendOutcome.RETRYABLE
}
