package com.aichat.app.data.repository

import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CollectCompletionTest {

    @Test
    fun `concatenates content deltas and ignores reasoning and usage`() = runTest {
        val events = flowOf(
            StreamEvent.ReasoningDelta("思考"),
            StreamEvent.ContentDelta("你"),
            StreamEvent.ContentDelta("好"),
            StreamEvent.Usage(1, 2),
            StreamEvent.Done("stop"),
        )
        val result = collectCompletion(events)
        assertEquals("你好", result.getOrNull())
    }

    @Test
    fun `failed event becomes failure with message`() = runTest {
        val events = flowOf(
            StreamEvent.ContentDelta("一半"),
            StreamEvent.Failed(429, "限流了"),
        )
        val result = collectCompletion(events)
        assertTrue(result.isFailure)
        assertEquals("限流了", result.exceptionOrNull()?.message)
    }

    @Test
    fun `thrown exception becomes failure`() = runTest {
        val events = flow<StreamEvent> {
            emit(StreamEvent.ContentDelta("a"))
            throw IOException("连接中断")
        }
        val result = collectCompletion(events)
        assertTrue(result.isFailure)
        assertEquals("连接中断", result.exceptionOrNull()?.message)
    }

    @Test
    fun `empty content is failure`() = runTest {
        val result = collectCompletion(flowOf(StreamEvent.Done("stop")))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("没有返回内容"))
    }

    @Test
    fun `whitespace-only content is failure`() = runTest {
        val result = collectCompletion(flowOf(StreamEvent.ContentDelta("   \n ")))
        assertTrue(result.isFailure)
    }
}
