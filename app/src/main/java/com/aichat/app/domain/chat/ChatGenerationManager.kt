package com.aichat.app.domain.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 一次生成任务的身份与进度快照，作为 UI 与任务管理器之间的协议：
 * requestId 标识一次请求（群聊一整轮共用一个）；
 * messageId 是当前正在流式输出的 pending 消息（群聊在成员间切换时更新）；
 * content/reasoning 是节流后的流式文本，页面重建后据此恢复展示。
 */
data class GenerationSnapshot(
    val requestId: String,
    val threadId: String,
    val messageId: String? = null,
    val speakerFriendId: String? = null,
    val content: String = "",
    val reasoning: String = "",
)

/**
 * 会话级生成任务管理器（纯 Kotlin、应用进程级单例）：
 * - 以 threadId 为键原子占用资格，同一会话最多一个有效生成，不同会话互不影响；
 * - 任务跑在应用级 CoroutineScope 上，返回聊天页或 ViewModel 销毁不会取消已提交的请求；
 * - 停止通过 [cancel] 取消对应 Job，网络层会随之取消 OkHttp Call；
 * - 终态落库由生成任务内部完成，管理器只在整轮结束时释放占用。
 */
class ChatGenerationManager {

    private val _active = MutableStateFlow<Map<String, GenerationSnapshot>>(emptyMap())
    val active: StateFlow<Map<String, GenerationSnapshot>> = _active.asStateFlow()

    private val cancels = HashMap<String, () -> Unit>()
    private val requestIds = HashMap<String, String>()

    fun snapshot(threadId: String): GenerationSnapshot? = _active.value[threadId]

    fun isGenerating(threadId: String): Boolean = _active.value.containsKey(threadId)

    /** 同步原子占用：同一会话已有任务时返回 false。在任务 Job 尚未创建前即可接受停止请求。 */
    @Synchronized
    fun tryAcquire(snapshot: GenerationSnapshot): Boolean {
        if (_active.value.containsKey(snapshot.threadId)) return false
        _active.value = _active.value + (snapshot.threadId to snapshot)
        requestIds[snapshot.threadId] = snapshot.requestId
        return true
    }

    /** 任务启动后绑定取消句柄；只在仍是同一个 requestId 且尚未释放时生效。 */
    @Synchronized
    fun attachCancelHandle(threadId: String, requestId: String, cancel: () -> Unit) {
        if (requestIds[threadId] != requestId) return
        if (!_active.value.containsKey(threadId)) return
        cancels[threadId] = cancel
    }

    /** 直接绑定 Job 的取消。 */
    fun attachJob(threadId: String, requestId: String, job: Job) {
        attachCancelHandle(threadId, requestId) { job.cancel(CancellationException("用户停止生成")) }
    }

    /** 更新流式进度，只有同一 requestId 的活跃任务才能更新。 */
    @Synchronized
    fun update(snapshot: GenerationSnapshot) {
        val existing = _active.value[snapshot.threadId] ?: return
        if (existing.requestId != snapshot.requestId) return
        _active.value = _active.value + (snapshot.threadId to snapshot)
    }

    /** 用户停止：取消当前会话的任务。返回是否确实存在活跃任务。 */
    fun cancel(threadId: String): Boolean {
        val cancel = synchronized(this) { cancels[threadId] } ?: return false
        cancel()
        return true
    }

    /** 整轮结束（正常/停止/失败/中断）释放占用；只有同一 requestId 才能释放。 */
    @Synchronized
    fun release(threadId: String, requestId: String) {
        if (requestIds[threadId] != requestId) return
        _active.value = _active.value - threadId
        requestIds.remove(threadId)
        cancels.remove(threadId)
    }

    @Synchronized
    fun clearAll() {
        _active.value = emptyMap()
        requestIds.clear()
        cancels.clear()
    }
}
