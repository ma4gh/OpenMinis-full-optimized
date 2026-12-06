package com.openminis.app.data

/**
 * Token 用量可见性：把每次请求的 token 花在哪了一行说清楚（006，智能度第 8 项）。
 *
 * 背景（未核实 1.15 源码细节，来自 001 审计的推断）：
 * 现在 token 用量是黑盒：请求发出去才知道花了多少，历史、
 * 工具结果、记忆各占多少没人知道，超了就直接报错。先让
 * 用量可见，用户和排障才能知道该裁哪一块——这是 001
 * 压缩和 006 working set 能不能调优的前提。
 *
 * 规则：
 * 1. 本文件不做 tokenizer、不估算 token：全部数字由调用方
 *    传入（provider 返回的用量，或调用方自己的估算函数），
 *    只做求和、判断和渲染，避免在这里引入一套不准的估算。
 * 2. total() = prompt + history + tool + memory + outputReserved。
 * 3. overBudget(limit)：total() > limit 时为 true；等于上限
 *    不算超（留一点余地给 provider 的计数误差）。
 * 4. renderStatusLine() 只返回一行中文，可直接显示在对话
 *    界面底部或打进日志，不带换行。
 *
 * 风险：
 * - 调用方传入的估算值和 provider 的实际计数值会有误差；
 *   状态行是“参考值”，不要拿它做精确扣费或硬性拦截，
 *   拦截仍以 provider 返回的真实用量和报错为准。
 *
 * 未核实点：
 * - 1.15 是否已有 token 用量上报字段、用量从哪取，均未核实。
 *   接线时按 006 README 的伪代码映射，不要假设字段名。
 */
data class TokenVisibility(
    /** 本次请求的 system prompt + 当前用户输入的 token 数。 */
    val promptTokens: Int = 0,
    /** 历史消息（含滚动摘要、working set）的 token 数。 */
    val historyTokens: Int = 0,
    /** 工具调用参数 + 工具返回结果的 token 数。 */
    val toolTokens: Int = 0,
    /** 注入的记忆文本的 token 数。 */
    val memoryTokens: Int = 0,
    /** 给模型输出预留的 token 数（max_tokens 一类）。 */
    val outputReserved: Int = 0,
) {
    /** 五项之和。 */
    fun total(): Int = promptTokens + historyTokens + toolTokens + memoryTokens + outputReserved

    /** 超出上限返回 true；等于上限不算超。 */
    fun overBudget(limit: Int): Boolean = total() > limit

    /** 还剩多少预算（可为负，表示已超）。 */
    fun remaining(limit: Int): Int = limit - total()

    /** 一行中文状态，可直接显示或打日志，不带换行。 */
    fun renderStatusLine(): String {
        return "Token：提示词 $promptTokens · 历史 $historyTokens · 工具 $toolTokens · " +
            "记忆 $memoryTokens · 预留输出 $outputReserved · 合计 ${total()}"
    }
}
