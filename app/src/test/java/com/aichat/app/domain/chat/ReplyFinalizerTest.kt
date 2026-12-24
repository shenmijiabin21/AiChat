package com.aichat.app.domain.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyFinalizerTest {

    @Test
    fun `normal finish is Complete`() {
        val outcome = ReplyFinalizer.decide(
            wasCancelled = false,
            failure = null,
            content = "你好",
            reasoning = "思考",
        )
        assertEquals(ReplyOutcome.Complete("你好", "思考"), outcome)
    }

    @Test
    fun `user stop takes precedence over failure`() {
        val outcome = ReplyFinalizer.decide(
            wasCancelled = true,
            failure = "boom",
            content = "部分内容",
            reasoning = null,
        )
        assertTrue(outcome is ReplyOutcome.Stopped)
        assertEquals("部分内容", (outcome as ReplyOutcome.Stopped).content)
    }

    @Test
    fun `stream exception becomes Failed with partial content`() {
        val outcome = ReplyFinalizer.decide(
            wasCancelled = false,
            failure = "连接中断",
            content = "一半",
            reasoning = "r",
        )
        assertEquals(ReplyOutcome.Failed("一半", "r", "连接中断"), outcome)
    }

    @Test
    fun `empty content without failure still Complete`() {
        val outcome = ReplyFinalizer.decide(
            wasCancelled = false,
            failure = null,
            content = "",
            reasoning = null,
        )
        assertEquals(ReplyOutcome.Complete("", null), outcome)
    }
}
