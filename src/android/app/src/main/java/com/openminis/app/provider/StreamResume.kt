package com.openminis.app.provider

import com.openminis.app.data.model.LLMMessage

/**
 * 流式断线续接（2026-12-06 用户要求：断线要能续，不要从头重来）。
 *
 * 原来的做法：重试时回滚本轮 partial block，下一轮把同一份
 * 请求原样重发，模型从头重新生成——已收的几百字白白作废，
 * 断线越频繁浪费越大。
 *
 * 新做法：重试时把已收到的文本当成 assistant 已输出的前缀
 * 接进请求，再补一句“继续输出，不要重复”，模型从断开处
 * 接着写。纯函数，不碰网络、不碰历史库。
 *
 * 安全边界：
 * - 只有纯文本 partial 才能续：已经开始调工具的那轮不续
 *   （工具调用一旦发出就不能“假装没发过”，重发会 double 执行）。
 * - 太短不续（< 20 字）：续接的提示词比省下的生成还贵。
 * - 续接文本只进“这次重发的请求”，不写进持久历史；下一轮
 *   正常成功后，历史里只有最终完整的一轮，不会多出一段
 *   “断掉的 assistant 消息”。
 */
object StreamResume {

    /** 值得续接的最短 partial 长度（字符）。 */
    const val MIN_RESUME_CHARS = 20

    /** 续接提示：让模型接着写，别从头复述。 */
    const val CONTINUE_HINT = "请继续输出，不要重复上面已经输出的内容，从断开处接着写。"

    /** 一轮断线时留下的状态（调用方在 catch 里记，下一轮用）。 */
    data class ResumeState(
        /** 本轮已收到的 assistant 文本。 */
        val partialText: String,
        /** 本轮已经开始的工具调用数（>0 就不能续）。 */
        val toolCallsStarted: Int,
    ) {
        fun shouldResume(): Boolean =
            partialText.length >= MIN_RESUME_CHARS && toolCallsStarted == 0
    }

    /**
     * 构造续接请求：在原请求末尾接一条 assistant 消息（已收文本）
     * + 一条 user 消息（继续提示）。太短直接返回原请求。
     */
    fun buildResumeMessages(original: List<LLMMessage>, partialText: String): List<LLMMessage> {
        if (partialText.length < MIN_RESUME_CHARS) return original
        return original +
            LLMMessage(role = LLMMessage.Role.ASSISTANT, content = partialText) +
            LLMMessage(role = LLMMessage.Role.USER, content = CONTINUE_HINT)
    }
}
