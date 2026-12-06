package com.openminis.app.tools

/**
 * 005 新 AI 工具：剪贴板（ClipboardTool）。
 *
 * 背景：agent 要能帮用户“把这段话复制好”“读一下我刚复制的内容”。
 * 剪贴板里经常是密码、验证码、地址，属于敏感数据；Android 10+
 * 还限制了后台应用读剪贴板，所以读操作必须收紧。
 *
 * 规则：
 * - 读只限前台：只有应用在前台时才允许读剪贴板（isForeground
 *   由调用方传入，本文件不判断前后台）；后台读一律拒绝。
 * - 写需用户确认：write 必须传 userConfirmed = true，否则拒绝，
 *   不静默写入。
 * - 单条上限 8192 字符：超长内容写入时截断到上限（truncate），
 *   不拒绝、不抛异常；读取时同样截断后再返回。
 * - 本文件是纯逻辑，不直接调 ClipboardManager，不依赖 Android
 *   框架，可 JVM 单元测试。真正的读写由调用方用 ClipboardManager
 *   实现 ClipboardStore，见 README 伪代码。
 *
 * 风险：
 * - 剪贴板内容不要写进持久日志、不要进长期记忆；读到的内容只
 *   用于当次回答。
 * - Android 10+ 后台读剪贴板会返回 null 或抛异常，调用方实现
 *   ClipboardStore 时要把异常吞掉并返回 null，不要让它崩掉 agent。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - 各 Android 版本剪贴板后台限制的具体行为未在真机验证；
 *   本文件只定策略，不保证所有版本表现一致。
 * - 8192 字符上限是本项目自定策略，不是系统限制。
 */
object ClipboardTool {

    /** 单条剪贴板内容的字符上限。 */
    const val MAX_CHARS = 8192

    /** 调用方用 ClipboardManager 实现的剪贴板存取。 */
    interface ClipboardStore {
        /** 读当前剪贴板文本；无内容返回 null。实现方负责吞掉系统异常。 */
        fun readText(): String?

        /** 写文本到剪贴板；返回 false 表示写入失败。 */
        fun writeText(text: String): Boolean
    }

    /** 读剪贴板的结果。 */
    sealed class ReadResult {
        /** 不在前台，拒绝读取。 */
        object DeniedNotForeground : ReadResult()

        /** 剪贴板为空。 */
        object Empty : ReadResult()

        /** 读到内容（已按上限截断）。 */
        data class Ok(val text: String) : ReadResult()
    }

    /** 写剪贴板的结果。 */
    sealed class WriteResult {
        /** 写入成功（内容已按上限截断）。 */
        object Ok : WriteResult()

        /** 未经用户确认，拒绝写入。 */
        object DeniedNoConsent : WriteResult()

        /** 底层写入失败。 */
        object Failed : WriteResult()
    }

    /** 把文本截断到单条上限；短文本原样返回。 */
    fun truncate(text: String): String =
        if (text.length <= MAX_CHARS) text else text.take(MAX_CHARS)

    /**
     * 读剪贴板。
     *
     * @param store 调用方提供的 ClipboardStore。
     * @param isForeground 应用当前是否在前台；false 时直接拒绝。
     */
    fun read(store: ClipboardStore, isForeground: Boolean): ReadResult {
        if (!isForeground) return ReadResult.DeniedNotForeground
        val text = store.readText()?.takeIf { it.isNotEmpty() }
            ?: return ReadResult.Empty
        return ReadResult.Ok(truncate(text))
    }

    /**
     * 写剪贴板。
     *
     * @param userConfirmed 用户是否已确认本次写入；false 时拒绝。
     */
    fun write(store: ClipboardStore, text: String, userConfirmed: Boolean): WriteResult {
        if (!userConfirmed) return WriteResult.DeniedNoConsent
        return if (store.writeText(truncate(text))) WriteResult.Ok
        else WriteResult.Failed
    }
}
