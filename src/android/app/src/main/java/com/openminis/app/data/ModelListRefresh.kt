package com.openminis.app.data

/**
 * 模型列表刷新节流（007，包体积 / 流畅度 P1-4）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架、
 * 不直接调网络 / ViewModel，可在 JVM 单元测试里直接跑。
 *
 * 背景：
 * - 模型列表（可用模型 / provider 列表）变化很慢，但若
 *   每次回前台、每次打开页面都全量刷新，会反复发请求、
 *   反复重建列表，浪费流量还让列表闪一下。
 *
 * 规则（[shouldRefresh]）：
 * - 从未刷新过（lastRefreshMs ≤ 0）：刷新（除非正在刷新）。
 * - 进行中的刷新去重：inFlight 为 true 时一律不发起
 *   新刷新，等这次的结果，不要并发刷两次。
 * - 后台：距离上次刷新 ≥ 6 小时（[BACKGROUND_INTERVAL_MS]）
 *   才刷新；不到 6 小时不刷。
 * - 回前台：距离上次刷新 ≥ 30 分钟
 *   （[FOREGROUND_INTERVAL_MS]）才刷新；30 分钟内回前台
 *   直接用缓存，不刷。也就是说“回前台最多 30 分钟一次”。
 * - 时钟回拨（nowMs < lastRefreshMs）时不刷新，避免
 *   时钟抖动触发一波无意义刷新。
 *
 * 风险：
 * - 本文件只决定“该不该刷”，不负责真的去拉列表；
 *   调用方刷新成功后必须把成功时间写回（[RefreshState]
 *   的 lastRefreshMs），否则下次判断永远认为“从未刷新”，
 *   会每次都刷。
 * - 刷新失败不要更新 lastRefreshMs，否则失败会被当成
 *   “刚刷过”，接下来 30 分钟 / 6 小时都不会再试。
 *
 * 未核实点：
 * - 6 小时 / 30 分钟是经验值，未核实上游模型列表的
 *   实际变更频率和现有刷新调用点；若上游已有更短的
 *   刷新间隔，先以本文件的节流为准，不要两套并存。
 * - 未验证节流对流量 / 列表闪烁的实际收益，不要写死百分比。
 */
object ModelListRefresh {

    /** 后台刷新间隔：6 小时。 */
    const val BACKGROUND_INTERVAL_MS = 6L * 60L * 60L * 1000L

    /** 回前台刷新间隔：30 分钟（回前台最多 30 分钟刷一次）。 */
    const val FOREGROUND_INTERVAL_MS = 30L * 60L * 1000L

    /**
     * 刷新状态：调用方持有，成功后更新 lastRefreshMs，
     * 刷新开始 / 结束时更新 inFlight。
     */
    data class RefreshState(
        /** 上次成功刷新的毫秒时间戳；≤ 0 表示从未成功刷新过。 */
        val lastRefreshMs: Long = 0L,
        /** 是否正在刷新中。 */
        val inFlight: Boolean = false,
    ) {
        /** 标记刷新开始（去重用）。 */
        fun markStarted(): RefreshState = copy(inFlight = true)

        /** 标记刷新成功结束：更新时间并清除 inFlight。 */
        fun markSucceeded(nowMs: Long): RefreshState =
            copy(lastRefreshMs = nowMs, inFlight = false)

        /** 标记刷新失败结束：不更新时间，只清除 inFlight。 */
        fun markFailed(): RefreshState = copy(inFlight = false)
    }

    /**
     * 现在该不该刷新模型列表。
     *
     * @param lastRefreshMs 上次成功刷新的毫秒时间戳；≤ 0 表示从未刷新。
     * @param nowMs 当前毫秒时间戳（调用方传入）。
     * @param isForeground 是否刚回前台；false 表示后台定时检查。
     * @param inFlight 是否已有一次刷新在进行中；true 时一律返回 false。
     */
    fun shouldRefresh(
        lastRefreshMs: Long,
        nowMs: Long,
        isForeground: Boolean,
        inFlight: Boolean = false,
    ): Boolean {
        if (inFlight) return false
        if (lastRefreshMs <= 0L) return true
        if (nowMs < lastRefreshMs) return false
        val intervalMs = if (isForeground) FOREGROUND_INTERVAL_MS else BACKGROUND_INTERVAL_MS
        return nowMs - lastRefreshMs >= intervalMs
    }

    /** shouldRefresh 的状态版重载，参数从 [RefreshState] 取。 */
    fun shouldRefresh(state: RefreshState, nowMs: Long, isForeground: Boolean): Boolean =
        shouldRefresh(state.lastRefreshMs, nowMs, isForeground, state.inFlight)

    /** 下次到期的毫秒时间戳（从未刷新过返回 nowMs，即“现在就到期”）。 */
    fun nextRefreshDueMs(lastRefreshMs: Long, nowMs: Long, isForeground: Boolean): Long {
        if (lastRefreshMs <= 0L) return nowMs
        val intervalMs = if (isForeground) FOREGROUND_INTERVAL_MS else BACKGROUND_INTERVAL_MS
        return lastRefreshMs + intervalMs
    }
}
