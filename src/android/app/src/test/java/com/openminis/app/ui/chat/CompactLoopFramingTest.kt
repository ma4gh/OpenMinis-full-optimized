package com.openminis.app.ui.chat

import com.openminis.app.ProductionSources
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T15] Compaction loop: transcript framing and old-task bleed (9f4edcc7c,
 * 655a8709d, b2353df64, 6732e39eb, 92370d9ab, cfa475937; issues #275 #235).
 *
 * User report: the summary after /compact had nothing to do with the
 * conversation — a fast model "answered" the last user turn of the transcript
 * instead of summarising it (15-char summary), and after a compaction the
 * agent resumed an OLD task the summary described as a goal.
 *
 * What is pinned here is the framing of the still-live single-shot
 * `generateCompactSummary` (called by the FastCompaction summarizer in
 * ChatViewModel.compactAllImpl): the transcript wrapper and the
 * past-tense / no-carry-over instruction. The framing / prompt wording is
 * pinned by source grep in the drift guard below.
 *
 * What used to live here — a `Splitter` port of the deleted
 * `generateCompactSummaryWithSplitting` (split on failure, merge halves,
 * depth cap 3, 6-call budget) and the tests that exercised it (over-length
 * input halved and joined, two unrelated halves merged without bleed, a
 * previous summary merged as background, fan-out bounded by the call
 * budget) — was deleted with that function. FastCompaction replaced it:
 * trim first, then at most ONE incremental summary of the oldest segment
 * (60s total budget, 25s single call, trim-only fallback). The new
 * behaviour is pinned by FastCompactionTest, including the replacement
 * for "one failed call never fans out" (exactly one summarizer call,
 * then trim-only) and for the rolling-summary merge framing.
 *
 * Divider placement after an in-loop compaction is already pinned by
 * CompactDividerPlacementTest (cfa475937) and is not duplicated here.
 */
// ── ports (file-level so the Framer can share them) ───────────────────────

/** Port of buildConversationTextForSummary (ChatViewModel ~L4465). */
private fun buildConversationTextForSummary(history: List<LLMMessage>): String = buildString {
    for (msg in history) {
        val role = msg.role.name.lowercase()
        val text = msg.content.take(500)
        if (text.isNotEmpty()) append(role).append(": ").append(text).append('\n')
        for (part in msg.contentParts) {
            when (part) {
                is AgentContentPart.Text -> append(role).append(": ").append(part.text.take(500)).append('\n')
                is AgentContentPart.ToolUse -> append(role).append(" [tool:").append(part.name).append("]: ")
                    .append(part.input.toString().take(200)).append('\n')
                is AgentContentPart.ToolResult -> append(role).append(" [result:").append(part.name).append("]: ")
                    .append(part.content.take(500)).append('\n')
                is AgentContentPart.ImageData -> append(role).append(" [image: ").append(part.mimeType).append("]\n")
            }
        }
    }
}

private const val FRAME_HEAD = "Compact this conversation into a context summary:\n\n"
private const val FRAME_TAIL = "\n\n---\nEND OF CONVERSATION TO COMPACT.\n\n"
private const val FRAME_INSTRUCTION =
    "Now generate a structured context summary following the system prompt " +
        "instructions. Do NOT continue the conversation above — summarize it. " +
        "Write everything in past tense, framed as \"what was discussed / what " +
        "was done\", NOT as an ongoing goal or todo list."

/** Port of the user-message construction in generateCompactSummary (~L4593). */
private fun compactUserMessage(conversationText: String): String =
    FRAME_HEAD + conversationText + FRAME_TAIL + FRAME_INSTRUCTION

/**
 * Minimal stand-in for the framing step of the live `generateCompactSummary`:
 * wrap the transcript the way production does, hand it to [leaf], return
 * what the leaf returns. No splitting, no budget, no recursion — the old
 * split-and-merge port that lived here went out with the function it
 * mirrored.
 */
private class Framer(private val leaf: (String) -> String) {
    fun summarize(messages: List<LLMMessage>): String =
        leaf(compactUserMessage(buildConversationTextForSummary(messages)))
}

class CompactLoopFramingTest {

    private fun u(t: String) = LLMMessage(LLMMessage.Role.USER, t)
    private fun a(t: String) = LLMMessage(LLMMessage.Role.ASSISTANT, t)

    // ── framing markers ────────────────────────────────────────────────────

    @Test
    fun `framing markers wrap the transcript and never leak into the summary`() {
        val history = listOf(u("please build TOPIC-ALPHA"), a("done"))
        val transcript = buildConversationTextForSummary(history)
        assertFalse("transcript itself carries no frame", transcript.contains("END OF CONVERSATION TO COMPACT"))
        val framed = compactUserMessage(transcript)
        assertTrue(framed.startsWith(FRAME_HEAD))
        assertTrue(framed.contains(FRAME_TAIL))
        assertTrue(framed.endsWith(FRAME_INSTRUCTION))
        assertTrue("transcript sits between head and tail",
            framed.indexOf(transcript) > framed.indexOf(FRAME_HEAD) && framed.indexOf(transcript) < framed.indexOf(FRAME_TAIL))
        // The last user turn is NOT the last thing the model reads — the
        // instruction is, which is what stops "answering" it.
        assertTrue(framed.lastIndexOf("user: please build") < framed.lastIndexOf("Do NOT continue the conversation above"))

        // A leaf that echoes only what sits between the markers yields a summary free of them.
        val s = Framer { f -> f.substringAfter(FRAME_HEAD).substringBefore(FRAME_TAIL).lines().first() }
        val summary = s.summarize(history)
        assertEquals("user: please build TOPIC-ALPHA", summary)
        assertFalse(summary.contains("END OF CONVERSATION"))
        assertFalse(summary.contains("Compact this conversation"))
    }

    // ── drift guard ────────────────────────────────────────────────────────

    @Test
    fun `drift guard - framing, past-tense prompt and summary wrapper still in production`() {
        val vm = ProductionSources.read("ui/chat/ChatViewModel.kt")
        assertTrue(vm.contains("append(\"Compact this conversation into a context summary:\\n\\n\")"))
        assertTrue(vm.contains("append(\"\\n\\n---\\nEND OF CONVERSATION TO COMPACT.\\n\\n\")"))
        assertTrue(vm.contains("Do NOT continue the conversation above — summarize it."))
        assertTrue(vm.contains("NOT as an ongoing goal or todo list."))
        // System prompt: past events, no carried-over objectives (old-task bleed).
        assertTrue(vm.contains("Do not invent ongoing objectives or carry-over tasks from old turns"))
        assertTrue(vm.contains("NOT a \"todo\" or \"pending\" list"))
        // Summary wrapper at read time: newest user instruction wins.
        assertTrue(vm.contains("The user's most recent message (below or in the next turn) takes precedence"))
        assertTrue(vm.contains("do not resume the old plan from this summary"))
        // The split-and-retry path is gone with FastCompaction: no splitter,
        // no 15-minute ceiling, no 6-call budget left in production. (The
        // single-shot summary the new path's summarizer calls is still
        // there — see the assertion below — so these are exact-name guards,
        // not a blanket "compaction is gone" check.)
        assertFalse(vm.contains("generateCompactSummaryWithSplitting"))
        assertFalse(vm.contains("COMPACT_MAX_TOTAL_MS"))
        assertFalse(vm.contains("MAX_COMPACT_LLM_CALLS"))
        assertTrue(vm.contains("private suspend fun generateCompactSummary(conversationText: String): String"))
    }
}
