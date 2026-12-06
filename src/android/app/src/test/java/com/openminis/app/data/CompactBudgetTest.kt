package com.openminis.app.data

import com.openminis.app.ui.chat.ChatViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-android-compact-runaway][T-compact-idle-timeout] The ceilings that bound a
 * compaction run — now the FastCompaction ceilings.
 *
 * History: compaction originally had no ceiling of its own (only each
 * provider's 10-minute OkHttp readTimeout), and the split-retry path could
 * issue 1+2+4+8 = 15 sequential leaf calls before depth 3 stopped it, so
 * slow calls accumulated into the ~20-minute hang users reported. The fix
 * for that — a total elapsed-time budget (15 minutes) — then caused the
 * opposite failure, because total elapsed time cannot tell a stuck run from
 * a long one: a healthy stream was cancelled at 150s mid-flight after
 * 7,488 events.
 *
 * The split-and-retry path that needed those ceilings is gone (the old
 * splitting function and its 15-minute / 6-call constants were deleted
 * with FastCompaction): compaction is now trim-first, then at most ONE
 * incremental summary call under [CompactionBudget] — single call 25s,
 * whole run 60s, then a trim-only fallback instead of another attempt.
 * These pin that arithmetic.
 *
 * [ChatViewModel.COMPACT_IDLE_TIMEOUT_MS] still exists: it guards the live
 * single-shot `generateCompactSummary` stream inside the 25s single-call
 * cap, and its sizing against the provider socket timeout is still pinned
 * below.
 */
class CompactBudgetTest {

    @Test
    fun `single-call timeout is the working limit and total budget is the backstop`() {
        // [FastCompaction] The ordering IS the design: one summary call must
        // always fit inside the whole-run budget, or the total cap could fire
        // mid-call and the "60s, then trim-only" contract would be a lie.
        assertTrue(
            "single-call timeout must fit inside the total budget",
            CompactionBudget.DEFAULT_SINGLE_CALL_TIMEOUT_MS < CompactionBudget.DEFAULT_TOTAL_BUDGET_MS,
        )
    }

    @Test
    fun `idle timeout lands before the providers' socket read timeout`() {
        // Unchanged: COMPACT_IDLE_TIMEOUT_MS still guards the live
        // generateCompactSummary stream (see class KDoc). Providers use a
        // 10-minute OkHttp readTimeout, which is itself an idle timer. Ours
        // must fire first, or a dead stream surfaces as a raw socket error
        // with no message instead of our own "stalled" path.
        val providerReadTimeoutMs = 10 * 60 * 1000L
        assertTrue(
            "idle timeout (${ChatViewModel.COMPACT_IDLE_TIMEOUT_MS}ms) must be under " +
                "the provider read timeout (${providerReadTimeoutMs}ms)",
            ChatViewModel.COMPACT_IDLE_TIMEOUT_MS < providerReadTimeoutMs,
        )
    }

    @Test
    fun `the reported regression is cut by the total budget, not by a stuck-stream misdiagnosis`() {
        // The run from /tmp/minis-compact-timeout-2026-09-02.log: cancelled at
        // 150s having received 7,488 SSE events and 19,459 characters — data
        // arriving continuously, gaps between chunks in the millisecond range.
        val reportedRunMs = 150_179L
        val largestObservedGapMs = 2_400L // the widest inter-event gap in that log
        assertTrue(
            "a continuously-streaming run must not trip the idle timer",
            largestObservedGapMs < ChatViewModel.COMPACT_IDLE_TIMEOUT_MS,
        )
        // Under FastCompaction that run is cut at the 60s total budget and
        // falls back to the trimmed history — it never reaches the old
        // 15-minute ceiling, because that ceiling (and the split path that
        // needed it) no longer exists.
        assertTrue(
            "the 150s run must be bounded by the 60s total budget",
            reportedRunMs > CompactionBudget.DEFAULT_TOTAL_BUDGET_MS,
        )
    }

    @Test
    fun `total budget is the 60 second cap`() {
        assertEquals(60_000L, CompactionBudget.DEFAULT_TOTAL_BUDGET_MS)
    }

    @Test
    fun `a silent stream is not retried by splitting`() {
        // Unchanged: shouldSplitOnError is still the live error classifier
        // (CompactSplitPredicateTest pins the full table). A stream that went
        // quiet was already accepted and streaming, so halving it would just
        // issue more calls into the same broken pipe — and there is no split
        // retry left to trigger.
        assertTrue(
            "idle timeout must not trigger the split retry",
            !ChatViewModel.shouldSplitOnError(
                ChatViewModel.Companion.CompactIdleTimeoutException("no data for 120s")
            ),
        )
    }

    @Test
    fun `at most one model call per compaction`() {
        // The old depth cap alone permitted 1+2+4+8 = 15 leaf calls; the old
        // call budget (6) only cut that to a third. FastCompaction allows
        // exactly one summary attempt — a failed call falls back to
        // trim-only, it never retries the same oversized request or fans
        // out into halves.
        assertEquals(1, CompactionBudget.DEFAULT_MAX_LLM_ATTEMPTS)
    }

    @Test
    fun `worst case is bounded at 60 seconds plus a local trim`() {
        // [T-compact-idle-timeout] What still matters is that SOME finite
        // bound exists, so a looping model cannot hold the compact lock
        // forever. The bound is now the 60s total budget (plus the local,
        // model-free trim), not the old generous 15-minute backstop.
        val worstMs = CompactionBudget.DEFAULT_TOTAL_BUDGET_MS
        assertTrue("must stay bounded", worstMs <= 60_000L)
        assertTrue(
            "single call must fit in the worst case",
            CompactionBudget.DEFAULT_SINGLE_CALL_TIMEOUT_MS <= worstMs,
        )
    }
}
