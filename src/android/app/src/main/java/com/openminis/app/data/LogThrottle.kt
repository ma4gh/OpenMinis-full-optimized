package com.openminis.app.data

/**
 * 日志节流（007，包体积 / 流畅度 P1-3）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架
 * （不直接调 android.util.Log），可在 JVM 单元测试里直接跑。
 *
 * 背景：
 * - 高频重复日志（每帧 / 每次轮询一条 INFO / DEBUG）会
 *   拖慢主线程、撑大日志文件，排查时还把关键日志淹没。
 *   节流不是不记日志，是让同一类日志在短时间内只留一条。
 *
 * 规则：
 * - ERROR 永不节流、永不采样丢弃：错误日志丢了就查不到原因。
 * - WARN 不做时间节流（默认），但可配采样率（见下）。
 * - INFO / DEBUG：同一 tag 在 1 秒（[DEFAULT_MIN_INTERVAL_MS]）
 *   内只放 1 条，多余的丢弃并计入 [ThrottleStats.throttled]。
 * - 采样率（sampleRate，0.0–1.0）：INFO / DEBUG / WARN
 *   在通过时间节流后，再按采样率放行；ERROR 不采样。
 *   采样用调用方传入的确定性 roll 值（0.0 ≤ roll < 1.0），
 *   不在内部用随机数，这样单元测试可复现；生产调用方
 *   可传 Math.random() 或按计数取模。
 * - 计数（budget）：[stats] 记录 seen / emitted /
 *   throttled / sampledOut，调用方可定期上报或在
 *   日志里看“丢了多少”，不要静默丢日志。
 *
 * 风险：
 * - 本类是有状态的（按 tag 记上次放行时间），一个实例
 *   只供一个日志通道用；多线程共用时内部用 synchronized
 *   保护，但调用方不要每个调用点都 new 一个实例，
 *   否则节流状态每次都是空的，等于没节流。
 * - 时间取调用方传入的 nowMs，不要在内部调
 *   System.currentTimeMillis()，否则测试不可控；
 *   nowMs 回拨（时钟调整）时按“未到间隔”处理，即丢弃，
 *   不会因此放行一波日志。
 *
 * 未核实点：
 * - 1 秒间隔和默认采样率 1.0（不采样）是经验值，未在
 *   OpenMinis 真机上实测日志量下降幅度，不要写死百分比收益。
 * - 未核实上游现有日志调用点分布（哪些 tag 最吵），
 *   接入时应先按 stats 观察一周再调采样率。
 */
class LogThrottle(
    /** 同一 tag 两次放行之间的最短间隔（毫秒），默认 1 秒。 */
    val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    /** INFO / DEBUG / WARN 的采样率：1.0 = 全放行，0.0 = 全丢弃。 */
    val sampleRate: Double = DEFAULT_SAMPLE_RATE,
) {

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 1_000L
        const val DEFAULT_SAMPLE_RATE = 1.0
    }

    enum class Level {
        ERROR,
        WARN,
        INFO,
        DEBUG,
    }

    /** 节流计数：调用方可定期读取，不要静默丢日志。 */
    data class ThrottleStats(
        val seen: Long = 0L,
        val emitted: Long = 0L,
        val throttled: Long = 0L,
        val sampledOut: Long = 0L,
    )

    private val lastEmittedMsByTag = mutableMapOf<String, Long>()
    private var seenCount = 0L
    private var emittedCount = 0L
    private var throttledCount = 0L
    private var sampledOutCount = 0L

    init {
        require(minIntervalMs >= 0L) { "minIntervalMs must be >= 0, got: $minIntervalMs" }
        require(sampleRate in 0.0..1.0) { "sampleRate must be in 0.0..1.0, got: $sampleRate" }
    }

    /** 当前计数快照。 */
    @Synchronized
    fun stats(): ThrottleStats = ThrottleStats(
        seen = seenCount,
        emitted = emittedCount,
        throttled = throttledCount,
        sampledOut = sampledOutCount,
    )

    /** 清空计数和各 tag 的上次放行时间（测试 / 通道重置用）。 */
    @Synchronized
    fun reset() {
        lastEmittedMsByTag.clear()
        seenCount = 0L
        emittedCount = 0L
        throttledCount = 0L
        sampledOutCount = 0L
    }

    /**
     * 这条日志是否放行。
     *
     * @param tag 日志 tag，节流按 tag 分组；空 tag 按 "" 归为一组。
     * @param level 日志级别；ERROR 直接放行。
     * @param nowMs 调用方传入的当前毫秒时间戳。
     * @param sampleRoll 采样掷骰值（0.0 ≤ roll < 1.0），
     *   roll < sampleRate 才放行；ERROR 不看这个值。
     */
    @Synchronized
    fun shouldEmit(
        tag: String,
        level: Level,
        nowMs: Long,
        sampleRoll: Double = 0.0,
    ): Boolean {
        seenCount++
        if (level == Level.ERROR) {
            emittedCount++
            return true
        }
        // WARN 不做时间节流，只采样；INFO / DEBUG 先做时间节流。
        if (level == Level.INFO || level == Level.DEBUG) {
            val last = lastEmittedMsByTag[tag]
            if (last != null && nowMs - last < minIntervalMs) {
                throttledCount++
                return false
            }
        }
        if (sampleRoll >= sampleRate) {
            sampledOutCount++
            return false
        }
        lastEmittedMsByTag[tag] = nowMs
        emittedCount++
        return true
    }
}
