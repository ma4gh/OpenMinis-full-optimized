package com.openminis.app.data

/**
 * 计划检查点：多步任务做到一半失败时，从“最后一个好状态”续跑，而不是重跑全程（006，智能度第 5 项）。
 *
 * 背景（未核实 1.15 源码细节，来自 001 审计的推断）：
 * 代理执行多步计划时一步失败，常见做法是整轮重来——前面
 * 已成功的工具调用、已写的文件全白做，既烧 token 又容易
 * 在重跑时撞上不一样的状态。检查点把“做到哪了”记下来，
 * 失败只回退到最后一个 DONE 的步骤。
 *
 * 规则（写死在类里）：
 * 1. 步骤按加入顺序执行；DONE 的步骤永不重跑。
 * 2. markFailed 会把 attempted + 1。失败步有 1 次重试机会：
 *    attempted == 1 时 rollbackToLastGood() 仍把它留在待做
 *    清单里；attempted >= 2（重试 1 次后仍失败）就跳过，
 *    记入失败清单，不再阻塞后面的步骤。
 * 3. rollbackToLastGood() 只返回“最后一个 DONE 之后”的待做
 *    步骤，不返回已 DONE 的步骤——这就是“不重跑全程”。
 * 4. 没有任何 DONE 步骤时，回退点就是起点，待做清单是全部
 *    未跳过的步骤。
 *
 * 风险：
 * - 本类只记“步骤状态”，不管步骤的副作用能不能安全重跑。
 *   调用方必须保证：重试的步骤是幂等的（写文件先写临时
 *   文件再替换、建资源先查存在），否则重试本身会制造脏状态。
 * - 跳过的失败步可能导致后续步骤缺输入；调用方在继续执行
 *   前应把 skipped 告诉模型，让它决定是换方案还是停下，
 *   不要静默继续。
 *
 * 未核实点：
 * - 1.15 是否已有计划/步骤的数据结构、失败时是否真的重跑
 *   全程，均未核实。接线时按 006 README 的伪代码把已有
 *   步骤状态映射成 Step，不要假设字段名。
 */
class PlanCheckpoint {

    enum class StepStatus { TODO, DONE, FAILED }

    data class Step(
        val id: String,
        val title: String,
        val status: StepStatus = StepStatus.TODO,
        /** 本步已尝试次数（含第一次执行）。markFailed() 时 +1。 */
        val attempted: Int = 0,
    )

    /** rollbackToLastGood() 的返回。 */
    data class RollbackResult(
        /** 回退后还要做的步骤（按原顺序，已 DONE 的不在里面）。 */
        val remaining: List<Step>,
        /** 重试 1 次后仍失败、已被跳过的步骤。调用方应告诉模型。 */
        val skipped: List<Step>,
        /** 回退到的步骤 id（最后一个 DONE 的步骤），没有则为 null。 */
        val rolledBackToStepId: String?,
    )

    data class Progress(
        val done: Int,
        val total: Int,
    ) {
        /** 完成百分比 0~100，总数为 0 时返回 0。 */
        val percent: Int get() = if (total == 0) 0 else (done * 100 / total)
    }

    /** 最多重试几次。1 次，写死：失败 → 重试 1 次 → 再失败就跳过。 */
    companion object {
        const val MAX_ATTEMPTS = 2

        /**
         * 工具调用映射成的步骤 id（任务 5）：工具名 + 参数 JSON 的 hash。
         * 同名同参的重复调用算同一步——模型对着同一个失败调用重发时
         * attempted 才会累到 2 而进 skipped；不同参数是不同的步。
         * hash 冲突在启发式去重里可接受（只影响“跳过提醒”，不影响执行）。
         */
        fun stepId(toolName: String, argsJson: String): String =
            "$toolName:${argsJson.hashCode()}"
    }

    private val steps = ArrayList<Step>()

    /** 加入一步。id 重复时不重复加入，返回 false；成功返回 true。 */
    fun addStep(id: String, title: String): Boolean {
        if (steps.any { it.id == id }) return false
        steps.add(Step(id = id, title = title))
        return true
    }

    /** 标记一步完成。id 不存在返回 false。 */
    fun markDone(id: String): Boolean = update(id) { it.copy(status = StepStatus.DONE) }

    /** 标记一步失败，attempted + 1。id 不存在返回 false。 */
    fun markFailed(id: String): Boolean =
        update(id) { it.copy(status = StepStatus.FAILED, attempted = it.attempted + 1) }

    /** 当前全部步骤快照（按加入顺序）。 */
    fun snapshot(): List<Step> = steps.toList()

    /** 完成进度。 */
    fun progress(): Progress {
        val done = steps.count { it.status == StepStatus.DONE }
        return Progress(done = done, total = steps.size)
    }

    /**
     * 回退到最后一个 DONE 的步骤，返回回退后的待做清单。
     * - 最后一个 DONE 之前的步骤一律不返回（不重跑）。
     * - 最后一个 DONE 之后的 FAILED 步骤：attempted < 2 留在
     *   remaining 里等一次重试；attempted >= 2 进 skipped。
     * - TODO 步骤全部留在 remaining 里。
     */
    fun rollbackToLastGood(): RollbackResult {
        val lastGoodIndex = steps.indexOfLast { it.status == StepStatus.DONE }
        val tail = if (lastGoodIndex < 0) steps else steps.subList(lastGoodIndex + 1, steps.size)
        val remaining = ArrayList<Step>()
        val skipped = ArrayList<Step>()
        for (step in tail) {
            when {
                step.status == StepStatus.FAILED && step.attempted >= MAX_ATTEMPTS -> skipped.add(step)
                step.status == StepStatus.DONE -> { /* 尾部不应有 DONE，防御性跳过 */ }
                else -> remaining.add(step)
            }
        }
        return RollbackResult(
            remaining = remaining,
            skipped = skipped,
            rolledBackToStepId = if (lastGoodIndex < 0) null else steps[lastGoodIndex].id,
        )
    }

    private fun update(id: String, transform: (Step) -> Step): Boolean {
        val index = steps.indexOfFirst { it.id == id }
        if (index < 0) return false
        steps[index] = transform(steps[index])
        return true
    }
}
