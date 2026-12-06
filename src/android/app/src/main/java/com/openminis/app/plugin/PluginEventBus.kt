package com.openminis.app.plugin

/**
 * 008 事件总线：插件之间的类型化事件（DSH 事件模型的移植）。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），docs/architecture.md
 * 的 Events 一节（只读网页核对 2026-12-05）：
 * - 三个域：Session events（ durable，要进日志）、Agent events
 *   （`agent/`，活的 Agent 事件）、Capability events
 *   （`fs/`、`tools/`、`telemetry/`，给能力缝合挂策略）。
 * - "Waterfall listeners MUST call `next()` to delegate;
 *   returning without it short-circuits the chain."
 *   ——瀑布流监听器必须调 `next()` 才往下传，不调就截断。
 * - "Model-visible ⟺ logged: anything that reaches a model
 *   request must be reconstructable from the session log."
 *   ——进模型的东西必须能从日志里重建。
 * - 工具管道：`tool/call* -> tools/pre-execute ->
 *   tools/execute -> tools/post-execute -> tool/result*`。
 *
 * 落到 OpenMinis 上：
 * - dsh 的 Cordis 事件总线改成这个小总线：纯逻辑，不碰
 *   Android 框架；宿主在真正发模型请求前按
 *   `isModelVisible` 的规则把事件记进会话日志。
 * - 瀑布流用 `Waterfall`：监听器链按注册顺序跑，每一个
 *   必须调 `next()` 才继续；任何一个不调，后面的都不跑，
 *   返回 `ShortCircuited`（调用方要知道链被截断了）。
 */
object PluginEventBus {

    /** 事件域（与 dsh 的三个域一一对应）。 */
    enum class Domain {
        /** 会话事件：要进日志，重启后还能重建。 */
        SESSION,

        /** Agent 事件：活的执行过程（step、status、request）。 */
        AGENT,

        /** 能力事件：给某个能力缝挂策略与适配器。 */
        CAPABILITY,
    }

    /** 一条事件。 */
    data class PluginEvent(
        val domain: Domain,
        /** 事件名，例如 `tools/pre-execute`、`plugin/loaded`。 */
        val name: String,
        /** 载荷（调用方按事件名约定的键写，纯数据，不放对象引用）。 */
        val payload: Map<String, String> = emptyMap(),
        /** 这条事件会不会进模型请求：会进的必须能从会话日志重建。 */
        val modelVisible: Boolean = false,
    )

    /** 瀑布流的结果。 */
    sealed class WaterfallResult {
        /** 链跑完了。 */
        object Completed : WaterfallResult()

        /** 第 index 个监听器没调 next()，链被截断，后面的没跑。 */
        data class ShortCircuited(val atIndex: Int, val listenerName: String) : WaterfallResult()
    }

    /**
     * 瀑布流监听器：收到事件后必须调 `next()` 才继续往下传；
     * 不调就截断（返回 ShortCircuited，调用方要处理）。
     * `next` 由调用方（Waterfall.run）注入，监听器只管调它。
     */
    fun interface WaterfallListener {
        fun onEvent(event: PluginEvent, next: () -> Unit)
    }

    /** 一条瀑布流：按注册顺序跑监听器。 */
    class Waterfall(val name: String) {
        private val listeners = mutableListOf<Pair<String, WaterfallListener>>()

        fun addListener(listenerName: String, listener: WaterfallListener) {
            listeners += listenerName to listener
        }

        fun size(): Int = listeners.size

        /** 按注册顺序跑监听器；任何一个不调 next() 就截断并返回 ShortCircuited。 */
        fun run(event: PluginEvent): WaterfallResult {
            var i = 0
            while (i < listeners.size) {
                val (listenerName, listener) = listeners[i]
                var nextCalled = false
                listener.onEvent(event) { nextCalled = true }
                if (!nextCalled) return WaterfallResult.ShortCircuited(i, listenerName)
                i++
            }
            return WaterfallResult.Completed
        }
    }

    /** 检查一条事件能不能进模型：进模型的必须有日志重建的办法（调用方保证）。 */
    fun checkModelVisible(event: PluginEvent, hasLogEntry: Boolean): String? {
        if (event.modelVisible && !hasLogEntry) {
            return "事件 ${event.name} 会进模型请求，但没有对应的会话日志，无法重建"
        }
        return null
    }
}
