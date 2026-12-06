package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** AttentionQueue 的 JVM 单元测试。纯逻辑，无 Android 框架。 */
class AttentionQueueTest {

    @Test
    fun `unanswered attention puts stage in person answer first`() {
        assertEquals(
            AttentionQueue.Stage.PERSON_ANSWER,
            AttentionQueue.stageOf(AttentionQueue.ReportKind.PROGRESS, hasUnansweredAttention = true, hasAssignmentRunning = true),
        )
    }

    @Test
    fun `ready report means person review, blocked means person blocked`() {
        assertEquals(
            AttentionQueue.Stage.PERSON_REVIEW,
            AttentionQueue.stageOf(AttentionQueue.ReportKind.READY, hasUnansweredAttention = false, hasAssignmentRunning = false),
        )
        assertEquals(
            AttentionQueue.Stage.PERSON_BLOCKED,
            AttentionQueue.stageOf(AttentionQueue.ReportKind.FAILED, hasUnansweredAttention = false, hasAssignmentRunning = false),
        )
    }

    @Test
    fun `waiting report is idle, progress without assignment is queued`() {
        assertEquals(
            AttentionQueue.Stage.IDLE,
            AttentionQueue.stageOf(AttentionQueue.ReportKind.WAITING, hasUnansweredAttention = false, hasAssignmentRunning = false),
        )
        assertEquals(
            AttentionQueue.Stage.WORKING_QUEUED,
            AttentionQueue.stageOf(AttentionQueue.ReportKind.PROGRESS, hasUnansweredAttention = false, hasAssignmentRunning = false),
        )
    }

    @Test
    fun `panel sorts unanswered first then by time`() {
        val a = AttentionQueue.Attention(id = "a", question = "删吗？", createdAtMs = 2L)
        val b = AttentionQueue.Attention(id = "b", question = "发吗？", createdAtMs = 1L)
        val sorted = AttentionQueue.sortForPanel(listOf(a, b), answeredIds = setOf("b"))
        assertEquals(listOf(a, b), sorted)
    }

    @Test
    fun `honest summary marks draft and reports failure as failure`() {
        val s = AttentionQueue.honestSummary(AttentionQueue.ReportKind.READY, isDraft = true, detail = "改了 3 个文件")
        assertTrue(s.contains("草稿"))
        assertTrue(AttentionQueue.honestSummary(AttentionQueue.ReportKind.FAILED, isDraft = false, detail = "超时").startsWith("失败"))
    }
}
