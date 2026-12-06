package com.openminis.app.config

import android.content.Context
import com.openminis.app.data.repository.ChatRepository
import com.openminis.app.data.repository.EnvVarRepository
import com.openminis.app.data.repository.ProviderRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single source of truth for every configurable setting in the app.
 *
 * Add a new setting in four steps:
 *   1. Pick a dot-path id (`appearance.theme`, `browser.uaProfile`, …).
 *   2. Construct a [ConfigField] (or a [ConfigCollection] for dynamic
 *      children) and register it in `ConfigBuiltins`.
 *   3. Say how it reads to a person: pass `readable =` (a ConfigReadable —
 *      bool / enum labels / number unit / id → name …) and add its label
 *      keys to ConfigReadableStrings + strings_config_readable.xml.
 *      [T-config-readable] This is required: the field does not compile
 *      without it, `ConfigReadable.generic(reason)` is the only (logged)
 *      opt-out, and ConfigReadableKeysTest fails on a key with no zh /
 *      zh-rTW translation.
 *   4. Done — the offload bridge, confirmation gate, audit log, revert
 *      flow, and topic-help output all derive from this registry.
 *
 * Mirrors iOS `ConfigRegistry`. The Android side is plain mutable maps
 * (no actor isolation needed — handler threads are the writers and the
 * registry is initialized once at boot; an early [ConfigRegistry.get]
 * waits briefly for init instead of throwing — see [ConfigRegistry.Companion.get]).
 */
class ConfigRegistry internal constructor() {
    private val fields = LinkedHashMap<String, ConfigField>()
    private val collections = LinkedHashMap<String, ConfigCollection>()
    private val initialized = AtomicBoolean(false)

    fun register(field: ConfigField) {
        fields[field.path] = field
    }

    fun register(collection: ConfigCollection) {
        collections[collection.basePath] = collection
    }

    /**
     * Look up a field by path. Handles both flat fields and collection
     * children (`<base>.<id>.<leaf>`). Returns null for unknown paths.
     */
    fun resolveField(path: String): ConfigField? {
        fields[path]?.let { return it }
        val (base, id, leaf) = splitCollectionPath(path) ?: return null
        val coll = collections[base] ?: return null
        // [T-config-path-dotted-id] OpenMinis#390. Match by LEAF, not by the
        // whole path. The collection builds its canonical path from its own
        // spelling of the id (the pre-#390 `~d`-escaped model id, or an alias),
        // which the caller's spelling need not equal — whole-path comparison
        // would turn a correctly split path back into `unknown_path`. Leaves
        // are unique within one child.
        return coll.fields(forId = id).firstOrNull { leafOf(it.path) == leaf }
    }

    /**
     * [T-config-path-dotted-id] OpenMinis#390. The `reason` for an
     * `unknown_path` answer, saying which part was wrong and how to find the
     * right one. The error code stays `unknown_path`; only the text changes.
     * Keep the wording in step with iOS `ConfigRegistry.explainUnknownPath`
     * (cef38f13b) — the two are compared byte for byte by ConfigPathSplitTest.
     */
    fun explainUnknownPath(path: String): String {
        val dot = path.indexOf('.')
        val base = if (dot >= 0) path.substring(0, dot) else path
        val topicKnown = collections[base] != null ||
            fields.values.any { it.access != ConfigAccess.HIDDEN && (it.path == base || it.path.startsWith("$base.")) }
        if (base.isEmpty() || !topicKnown) {
            return "No topic '$base'. Run `minis-config list-topics`."
        }
        val coll = collections[base]
        if (coll == null || dot < 0) {
            return "No registered field at '$path'."
        }
        val rest = path.substring(dot + 1)
        fun leaves(id: String): List<String> =
            coll.fields(forId = id).filter { it.access != ConfigAccess.HIDDEN }.map { leafOf(it.path) }
        // The whole remainder is an entry id (dots allowed): no field given.
        val entryLeaves = leaves(rest)
        if (entryLeaves.isNotEmpty()) {
            return "'$path' names an entry, not a field. Append a field, e.g. $base.$rest.${entryLeaves[0]}. Fields: ${entryLeaves.joinToString(", ")}."
        }
        val split = splitCollectionPath(path)
        if (split != null) {
            val (_, id, leaf) = split
            val idLeaves = leaves(id)
            if (idLeaves.isNotEmpty()) {
                return "Unknown field '$leaf' for $base entry '$id'. Fields: ${idLeaves.joinToString(", ")}."
            }
            return noEntryReason(base, id)
        }
        return noEntryReason(base, rest)
    }

    fun collection(basePath: String): ConfigCollection? = collections[basePath]

    /**
     * [T-config-readable] Every registered field, plus one representative
     * child's fields per collection. Used by the launch-time readable-template
     * validation only.
     */
    fun allFieldsForValidation(): List<ConfigField> {
        val out = ArrayList<ConfigField>(fields.values)
        for (c in collections.values) {
            val first = runCatching { c.childIds().firstOrNull() }.getOrNull() ?: continue
            out.addAll(runCatching { c.fields(forId = first) }.getOrDefault(emptyList()))
        }
        return out.sortedBy { it.path }
    }

    /** All registered top-level field paths (excluding hidden), sorted. */
    fun allVisibleFieldPaths(): List<String> =
        fields.values
            .filter { it.access != ConfigAccess.HIDDEN }
            .map { it.path }
            .sorted()

    /** Topic names = unique first segments of every visible path / collection base. Sorted. */
    fun topics(): List<String> {
        val set = LinkedHashSet<String>()
        for (f in fields.values) {
            if (f.access == ConfigAccess.HIDDEN) continue
            val head = f.path.substringBefore('.', missingDelimiterValue = "")
            if (head.isNotEmpty()) set.add(head)
        }
        for (c in collections.values) set.add(c.basePath)
        return set.sorted()
    }

    /**
     * All visible fields whose path equals `<topic>` (the bare topic
     * name — e.g. an aggregate `providers` summary) or starts with
     * `<topic>.`. When [topic] matches a registered collection, a
     * representative child's fields (using the first child id) are
     * also included so `topic-help <collection>` surfaces the per-
     * child schema instead of an empty list. Mirrors iOS.
     */
    fun fields(topic: String): List<ConfigField> {
        val out = ArrayList<ConfigField>()
        for (f in fields.values) {
            if (f.access == ConfigAccess.HIDDEN) continue
            if (f.path == topic || f.path.startsWith("$topic.")) out.add(f)
        }
        val coll = collections[topic]
        if (coll != null) {
            val firstId = coll.childIds().firstOrNull()
            if (firstId != null) {
                out.addAll(coll.fields(forId = firstId).filter { it.access != ConfigAccess.HIDDEN })
            }
        }
        return out.sortedBy { it.path }
    }

    companion object {
        /**
         * [T-config-path-dotted-id] OpenMinis#390. Split a collection child
         * path into (base, id, leaf): the topic runs to the FIRST dot, the
         * field starts after the LAST dot, and everything in between is the
         * entry id — dots and slashes included.
         *
         * Before this, the path was split with `limit = 3` into exactly three
         * parts, so an id was cut at its first dot:
         * `models.<uuid>/mimo-v2.6-pro.contextWindow` became id
         * `<uuid>/mimo-v2`, leaf `6-pro.contextWindow`, and every model id with
         * a dot (most of them: glm-5.1, gpt-4.1, …) answered `unknown_path`.
         * The earlier workaround escaped dots as `~d`, which no caller could
         * guess; `get models` prints the raw id.
         *
         * Relies on leaves being a single segment, which every collection
         * honours (guarded by ConfigPathSplitTest). Null when any part would be
         * empty or there are fewer than two dots (`topic.entry` names an entry,
         * not a field). Empty segments are NOT collapsed, so `models..x` stays
         * invalid. Same algorithm as iOS `splitCollectionPath` (cef38f13b).
         */
        fun splitCollectionPath(path: String): Triple<String, String, String>? {
            val first = path.indexOf('.')
            val last = path.lastIndexOf('.')
            if (first < 0 || first >= last) return null
            val base = path.substring(0, first)
            val id = path.substring(first + 1, last)
            val leaf = path.substring(last + 1)
            if (base.isEmpty() || id.isEmpty() || leaf.isEmpty()) return null
            return Triple(base, id, leaf)
        }

        /** The part of a field path after its last dot. */
        fun leafOf(path: String): String = path.substringAfterLast('.')

        internal fun noEntryReason(base: String, id: String): String =
            "No entry '$id' under '$base'. Run `minis-config get $base` and use an entry_id verbatim — ids may contain dots and slashes, no escaping needed: $base.<entry_id>.<field>."

        /**
         * Process-wide singleton. The first caller to invoke [init] wins;
         * subsequent calls are no-ops so idempotent registration is safe.
         */
        @Volatile private var INSTANCE: ConfigRegistry? = null

        /**
         * How long [get] waits for [init] to finish before giving up.
         * Phase-2 puts init first and it normally takes tens of ms, so
         * 5 s is far above the real wait and far below any user-visible
         * stall budget; it only ever runs out when init never runs
         * (safe-mode launch) or is stuck.
         *
         * 分档（首次 10 s、后续 5 s）：见 [FIRST_GET_TIMEOUT_MS]。
         * 注意：这个 5_000 字面量被 ConfigRegistryGetRaceTest 以源码
         * 包含检查钉住，改值先改测试。
         */
        const val GET_TIMEOUT_MS = 5_000L

        /**
         * 首次用默认超时调 [get] 的等待上限（10 s）。冷启动时第一个到达
         * 的调用方最可能撞上“phase-2 init 还在跑”的窗口：init 本身是纯
         * 内存注册（registerInto 里没有 eager 的 DAO 读，见下），正常几十
         * ms，但慢设备上 IO 协程调度 + 首次类加载可能拖久，首 call 多给
         * 5 s，避免一次性的冷启动抖动就报 not initialized；之后的默认
         * 调用回落到 [GET_TIMEOUT_MS]——那时 init 要么已完成（直接返回）、
         * 要么已失败（latch 已倒数，立即抛失败原因）、要么根本没跑
         * （safe-mode），再等 10 s 没有意义。显式传了 timeoutMs 的调用
         * （测试 / 已有预算的调用方）一律按传进来的值，不参与分档。
         */
        const val FIRST_GET_TIMEOUT_MS = 10_000L

        /** 首个默认超时等待是否已被消耗（只影响 [get] 的预算选择）。 */
        private val firstDefaultWait = AtomicBoolean(false)

        /**
         * Counted down once an [init] attempt finishes — success or
         * failure. [get] waits on this, never on the companion monitor:
         * [init] holds `synchronized(this)` for the whole registerInto,
         * so waiting under that monitor would deadlock the very init
         * being waited for.
         */
        @Volatile private var initLatch = CountDownLatch(1)

        /** The failure of the last [init] attempt, if it threw before publishing. */
        @Volatile private var initFailure: Throwable? = null

        /**
         * The singleton, waiting briefly for [init] if it has not finished
         * yet instead of throwing on an early read.
         *
         * Race this closes: since the P0-4 async startup, [init] runs in
         * phase 2 on an IO coroutine while the UI is already released at
         * CORE_READY, so a caller (minis-config tool, audit revert, …)
         * could arrive in the tens-of-ms window before init and used to
         * get a bare "not initialized" throw. Now it waits for the real
         * registry instead.
         *
         * No silent fallback: there is no default / stale registry to
         * return — [init] is the only way one exists. Three outcomes:
         *  - init completes in time → the real registry;
         *  - an init attempt already failed → throws immediately with
         *    that failure as the cause (no pointless full-timeout wait
         *    on every call after a failed init);
         *  - nothing ever runs init (safe-mode launch skips it, or init
         *    is stuck) → throws after the staged budget with an explicit
         *    "not initialized" message: [FIRST_GET_TIMEOUT_MS] on the
         *    first default-timed call, [GET_TIMEOUT_MS] after that; an
         *    explicit [timeoutMs] is always honoured as passed.
         *    Safe-mode never reaches a caller in practice (its offload
         *    entry points are never registered), so this is a backstop,
         *    not a path.
         *
         * Callers are all background threads (offload-handler pool,
         * DebugRPC, IO-dispatched UI revert) — never the main thread —
         * so the bounded wait cannot ANR. Do not call this from the
         * main thread before init.
         */
        fun get(timeoutMs: Long = GET_TIMEOUT_MS): ConfigRegistry {
            INSTANCE?.let { return it }
            // 分档预算：只有用默认超时的首个调用拿 FIRST_GET_TIMEOUT_MS
            // （冷启动慢设备上 init 还在跑）；显式传了 timeoutMs 的按传进
            // 来的值，后续默认调用按 GET_TIMEOUT_MS。见 FIRST_GET_TIMEOUT_MS。
            val budgetMs = if (timeoutMs == GET_TIMEOUT_MS &&
                firstDefaultWait.compareAndSet(false, true)
            ) {
                FIRST_GET_TIMEOUT_MS
            } else {
                timeoutMs
            }
            val latch = initLatch
            val finished = try {
                latch.await(budgetMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
            INSTANCE?.let { return it }
            if (finished) {
                initFailure?.let {
                    throw IllegalStateException("ConfigRegistry init failed: ${it.message}", it)
                }
                error("ConfigRegistry init finished but published no registry; call init() from Application.onCreate")
            }
            error(
                "ConfigRegistry not initialized after waiting ${budgetMs}ms; " +
                    "init() either never ran (a safe-mode launch skips it) or is still running. " +
                    "Call init() from Application.onCreate",
            )
        }

        /**
         * Non-blocking read: the registry if init has finished, null
         * otherwise. For best-effort callers that already have a
         * fallback for "not ready" and must never stall — e.g. the
         * readable sentence for a field write, which degrades to the
         * generic sentence when the collection is unknown.
         */
        fun tryGet(): ConfigRegistry? = INSTANCE

        /** Test-only: install [registry] as the singleton, first-wins like [init]. */
        internal fun installForTest(registry: ConfigRegistry): ConfigRegistry {
            INSTANCE?.let { return it }
            synchronized(this) {
                INSTANCE?.let { return it }
                initFailure = null
                INSTANCE = registry
                initLatch.countDown()
                return registry
            }
        }

        /** Test-only: record a failed [init] attempt so [get] fails fast with its cause. */
        internal fun recordFailureForTest(cause: Throwable) {
            synchronized(this) {
                if (INSTANCE == null) {
                    initFailure = cause
                    initLatch.countDown()
                }
            }
        }

        /**
         * Test-only: clear the singleton so the next test starts
         * uninitialized. Must only be called when no [get] is waiting
         * (test setup / teardown) — a waiter holding the old latch
         * keeps waiting on it until its own timeout.
         */
        internal fun resetForTest() {
            synchronized(this) {
                INSTANCE = null
                initFailure = null
                initLatch = CountDownLatch(1)
                firstDefaultWait.set(false)
            }
        }

        fun init(
            context: Context,
            providerRepository: ProviderRepository,
            envVarRepository: EnvVarRepository,
            chatRepository: ChatRepository,
        ): ConfigRegistry {
            INSTANCE?.let { return it }
            synchronized(this) {
                INSTANCE?.let { return it }
                // A fresh attempt gets a fresh gate: a previous failed
                // attempt already counted the old latch down (see
                // finally below), and its failure is stale now.
                initLatch = CountDownLatch(1)
                initFailure = null
                val r = ConfigRegistry()
                try {
                    if (r.initialized.compareAndSet(false, true)) {
                        ConfigBuiltins.registerInto(
                            r, context, providerRepository, envVarRepository, chatRepository,
                        )
                        // [T-config-readable] Off the main thread: init runs in
                        // Application.onCreate, and expanding a collection child
                        // reads the database (thinking rules use runBlocking DAO
                        // calls). The check only logs, so nothing waits for it.
                        Thread({
                            runCatching {
                                com.openminis.app.config.readable.ConfigReadableRenderer
                                    .validateRegistry(r.allFieldsForValidation())
                            }
                        }, "ConfigReadableValidate").apply {
                            isDaemon = true
                            priority = Thread.MIN_PRIORITY
                        }.start()
                    }
                    INSTANCE = r
                    return r
                } catch (t: Throwable) {
                    // Recorded so get() fails fast with the cause instead
                    // of waiting out the whole timeout on every call.
                    initFailure = t
                    throw t
                } finally {
                    // Success or failure: wake any get() waiter. get()
                    // re-checks INSTANCE first, so a woken waiter sees
                    // the registry on success and the recorded failure
                    // on failure.
                    initLatch.countDown()
                }
            }
        }
    }
}
