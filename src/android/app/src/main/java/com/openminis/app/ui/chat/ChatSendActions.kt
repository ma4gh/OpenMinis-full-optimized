package com.openminis.app.ui.chat

import androidx.compose.runtime.MutableState

/**
 * [P0-1 续拆] 发送共享 holder。
 *
 * 发送入口只有 composer 在用，但它要读写的“发送时刻”状态（lastSendTimeMs、
 * voiceUsedSinceClear）同时被 composer 内的回车发送路径和 IME 残留抑制读
 * 写。集中到这里后 composer 只取一个 [ChatSendActions] 参数。
 *
 * lambda 本体仍定义在 ChatScreen 顶层（那里才有 viewModel / focus /
 * keyboard 等上下文），holder 每重组新建（不 remember），所以捕获的
 * lambda 永远是当前重组的那一份，不存在 stale 捕获。
 */
internal class ChatSendActions(
    /** 统一发送入口：语音未完成先等 ASR，否则走 performSendOrEnqueueNow。 */
    val performSendOrEnqueue: (String) -> Unit,
    /** 语音模式还欠文本时把发送挂起，等识别完成再提交；返回 true 表示已挂起。 */
    val deferSendUntilVoiceFinished: () -> Boolean,
    /** 发送后收起 composer（硬件键盘时保留焦点，继续打字）。 */
    val releaseComposerAfterSend: () -> Unit,
    /** 发送时刻提交 composer 输入模式（voice/text）并清 tracker。 */
    val noteSendForInputModePref: () -> Unit,
    /** 最近一次 UI 发送的时间戳：composer 用它丢弃发送后 300ms 内的 IME 残留提交。 */
    val lastSendTimeMs: MutableState<Long>,
    /** 本轮 composer 是否用过语音：发送时据此写输入模式偏好。 */
    val voiceUsedSinceClear: MutableState<Boolean>,
)
