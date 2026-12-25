package com.aichat.app.domain.chat

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatGenerationManagerTest {

    private fun snapshot(requestId: String = "r1", threadId: String = "t1") =
        GenerationSnapshot(requestId = requestId, threadId = threadId, messageId = "m1")

    @Test
    fun `acquire succeeds once per thread and rejects concurrent duplicate`() {
        val manager = ChatGenerationManager()
        assertTrue(manager.tryAcquire(snapshot()))
        assertFalse(manager.tryAcquire(snapshot(requestId = "r2")))
        assertTrue(manager.isGenerating("t1"))
        assertEquals("r1", manager.snapshot("t1")?.requestId)
    }

    @Test
    fun `different threads generate independently`() {
        val manager = ChatGenerationManager()
        assertTrue(manager.tryAcquire(snapshot(threadId = "t1")))
        assertTrue(manager.tryAcquire(snapshot(requestId = "r2", threadId = "t2")))
        assertTrue(manager.isGenerating("t1"))
        assertTrue(manager.isGenerating("t2"))
    }

    @Test
    fun `release requires matching request id`() {
        val manager = ChatGenerationManager()
        assertTrue(manager.tryAcquire(snapshot()))
        manager.release("t1", "wrong")
        assertTrue(manager.isGenerating("t1"))
        manager.release("t1", "r1")
        assertFalse(manager.isGenerating("t1"))
        assertNull(manager.snapshot("t1"))
    }

    @Test
    fun `update only applies to the active request`() {
        val manager = ChatGenerationManager()
        assertTrue(manager.tryAcquire(snapshot()))
        manager.update(snapshot().copy(content = "半截内容"))
        assertEquals("半截内容", manager.snapshot("t1")?.content)
        manager.update(snapshot(requestId = "stale").copy(content = "不应覆盖"))
        assertEquals("半截内容", manager.snapshot("t1")?.content)
    }

    /** 用户停止：取消 Job 后服务端 Collector 收到 CancellationException，且占用释放后同会话可重新发送。 */
    @Test
    fun `cancel cancels attached job and allows a new send after release`() = runBlocking {
        val manager = ChatGenerationManager()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        assertTrue(manager.tryAcquire(snapshot()))
        // 句柄在任务真正启动前就可以绑定（对应发送过程中、首包到达前停止）。
        var target: Job? = null
        manager.attachCancelHandle("t1", "r1") { target?.cancel() }
        val job = scope.launch {
            try {
                started.complete(Unit)
                while (isActive) delay(10)
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled.complete(Unit)
                throw e
            } finally {
                manager.release("t1", "r1")
            }
        }
        target = job
        started.await()
        assertTrue(manager.cancel("t1"))
        cancelled.await()
        job.join()
        assertFalse(manager.isGenerating("t1"))
        // 停止后可再次占用并发送。
        assertTrue(manager.tryAcquire(snapshot(requestId = "r2")))
        scope.cancel()
    }

    @Test
    fun `cancel without active task returns false`() {
        val manager = ChatGenerationManager()
        assertFalse(manager.cancel("none"))
    }

    @Test
    fun `clear all resets state`() {
        val manager = ChatGenerationManager()
        assertTrue(manager.tryAcquire(snapshot(threadId = "t1")))
        assertTrue(manager.tryAcquire(snapshot(requestId = "r2", threadId = "t2")))
        manager.clearAll()
        assertFalse(manager.isGenerating("t1"))
        assertFalse(manager.isGenerating("t2"))
    }
}
