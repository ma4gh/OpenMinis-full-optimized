package com.openminis.app.provider

import com.openminis.app.data.model.LLMMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * StreamResume 的 JVM 单元测试。纯逻辑。
 */
class StreamResumeTest {

    private val original = listOf(
        LLMMessage(role = LLMMessage.Role.USER, content = "你好"),
    )

    @Test
    fun `short partial does not resume`() {
        assertEquals(original, StreamResume.buildResumeMessages(original, "太短"))
        assertFalse(StreamResume.ResumeState("太短", toolCallsStarted = 0).shouldResume())
    }

    @Test
    fun `long text-only partial resumes with assistant prefix and continue hint`() {
        val partial = "这是已经收到的很长一段回答，断线前模型已经输出了这些内容。"
        val resumed = StreamResume.buildResumeMessages(original, partial)
        assertEquals(3, resumed.size)
        assertEquals(LLMMessage.Role.ASSISTANT, resumed[1].role)
        assertEquals(partial, resumed[1].content)
        assertEquals(LLMMessage.Role.USER, resumed[2].role)
        assertTrue(resumed[2].content.contains("继续"))
        assertTrue(StreamResume.ResumeState(partial, toolCallsStarted = 0).shouldResume())
    }

    @Test
    fun `partial with tool calls started never resumes`() {
        val partial = "这是已经收到的很长一段回答，断线前模型已经输出了这些内容。"
        assertFalse(StreamResume.ResumeState(partial, toolCallsStarted = 1).shouldResume())
    }
}
