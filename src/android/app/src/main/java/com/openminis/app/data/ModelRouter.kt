package com.openminis.app.data

/**
 * 模型路由：按任务类型选快模型还是强模型，强模型失败时自动降级一次（006，智能度第 6 项）。
 *
 * 背景（未核实 1.15 源码细节，来自 001 审计的推断）：
 * 所有任务（摘要、标题、推理、写代码、闲聊）都走同一个模型
 * 又贵又慢：摘要标题这种轻任务不需要强模型，推理写代码
 * 用快模型又容易错。路由把任务分流，轻任务走 FAST 省
 * token 和时间，重任务走 STRONG 保质量。
 *
 * 规则（写死在 route() 里）：
 * - SUMMARY / TITLE / CHAT → FAST。
 * - REASONING / CODING / TOOL_CALL → STRONG（有强模型时），
 *   没有强模型时走 FAST 并在原因里写明。
 * - recordFailure(tier) 记一次该档失败；之后同任务再路由，
 *   若本应走 STRONG，就自动降级 FAST 一次（downgraded =
 *   true，原因里写明），降级只消耗一次——下一次路由重新
 *   按正常规则走，不会永久锁死在 FAST 上。
 * - 降级是“按任务”的：A 任务触发的降级不影响 B 任务。
 *
 * 风险：
 * - 本文件是纯路由逻辑，不持有模型实例、不发请求；调用方
 *   负责把 FAST / STRONG 映射到真实的模型 id，映射错了
 *   路由再对也没用。
 * - recordFailure 的调用时机由调用方定：只应在“该档模型
 *   本身失败”（超时、5xx、配额）时记，任务本身失败
 *   （比如工具参数错）不应记，否则会误降级。
 * - 状态存在内存里（object 单例），进程重启即清零；这
 *   是有意的——降级是临时避险，不是永久配置。
 *
 * 未核实点：
 * - 1.15 是否支持配两个模型、模型 id / 切换入口均未核实。
 *   接线时按 006 README 的伪代码映射，不要假设 API 存在。
 * - CHAT / TOOL_CALL 的分流是本文件的判断（CHAT 走 FAST
 *   省成本、TOOL_CALL 走 STRONG 保准确），接入后可按
 *   实测效果调换。
 */
object ModelRouter {

    /** 任务类型。调用方按实际任务映射进来。 */
    enum class TaskKind {
        /** 对话压缩 / 生成滚动摘要。 */
        SUMMARY,
        /** 生成对话标题。 */
        TITLE,
        /** 需要多步推理的任务。 */
        REASONING,
        /** 写代码 / 改代码。 */
        CODING,
        /** 普通闲聊问答。 */
        CHAT,
        /** 带工具调用的代理回合。 */
        TOOL_CALL,
    }

    /** 模型档位，与具体模型 id 解耦，调用方映射。 */
    enum class ModelTier { FAST, STRONG }

    /** route() 的返回。 */
    data class Route(
        val tier: ModelTier,
        /** 一行原因，给日志和排障用，例如 "TITLE 走 FAST（轻任务）"。 */
        val reason: String,
        /** 本次是否因失败而降级。 */
        val downgraded: Boolean = false,
    )

    /** 记录过失败的档位。 */
    private val failedTiers = mutableSetOf<ModelTier>()

    /** 已消耗过降级的任务：每个任务只降级一次。 */
    private val downgradeUsedFor = mutableSetOf<TaskKind>()

    /**
     * @param task 任务类型。
     * @param strongAvailable 是否配了强模型。false 时一切走 FAST。
     */
    fun route(task: TaskKind, strongAvailable: Boolean): Route {
        val normalTier = when (task) {
            TaskKind.SUMMARY, TaskKind.TITLE, TaskKind.CHAT -> ModelTier.FAST
            TaskKind.REASONING, TaskKind.CODING, TaskKind.TOOL_CALL -> ModelTier.STRONG
        }
        if (normalTier == ModelTier.FAST || !strongAvailable) {
            val why = if (!strongAvailable && normalTier == ModelTier.STRONG) {
                "$task 无强模型可用，走 FAST"
            } else {
                "$task 走 FAST（轻任务）"
            }
            return Route(tier = ModelTier.FAST, reason = why)
        }
        // 本应走 STRONG：检查是否要降级一次。
        if (ModelTier.STRONG in failedTiers && task !in downgradeUsedFor) {
            downgradeUsedFor.add(task)
            return Route(
                tier = ModelTier.FAST,
                reason = "$task 强模型刚失败过，临时降级 FAST 一次",
                downgraded = true,
            )
        }
        return Route(tier = ModelTier.STRONG, reason = "$task 走 STRONG（重任务）")
    }

    /**
     * 记录一次某档模型的失败（超时 / 5xx / 配额耗尽这类模型
     * 本身的问题）。任务本身失败不要调这个方法。
     */
    fun recordFailure(tier: ModelTier) {
        failedTiers.add(tier)
    }

    /** 某档模型恢复后调用，清除失败记录（下次路由重新按正常规则走）。 */
    fun clearFailure(tier: ModelTier) {
        failedTiers.remove(tier)
        // 该档恢复后，之前消耗过的降级也清掉，允许以后再降级一次。
        if (tier == ModelTier.STRONG) downgradeUsedFor.clear()
    }

    /** 单元测试 / 进程内重置用。 */
    fun reset() {
        failedTiers.clear()
        downgradeUsedFor.clear()
    }

    /** 失败时的兜底顺序：先 STRONG，不行再 FAST。调用方按此顺序重试。 */
    fun fallbackOrder(): List<ModelTier> = listOf(ModelTier.STRONG, ModelTier.FAST)
}
