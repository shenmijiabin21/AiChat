package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.remote.ProviderRuntime
import com.aichat.app.data.remote.RemoteResult
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatThread
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository @Inject constructor(
    private val threadDao: ThreadDao,
    private val messageDao: MessageDao,
    private val friendDao: FriendDao,
    private val providerRepository: ProviderRepository,
    private val llmGateway: LlmGateway,
) {
    val threads: Flow<List<ChatThread>> = threadDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun messages(threadId: String): Flow<List<Message>> =
        messageDao.observeByThread(threadId).map { list -> list.map { it.toDomain() } }

    suspend fun thread(threadId: String): ChatThread? = threadDao.findById(threadId)?.toDomain()

    /**
     * 聊天页入口参数解析：先按 threadId 找，找不到再按 friendId 找私聊线程；
     * 若朋友存在但还没有线程，则创建。返回 null 表示两边都找不到。
     */
    suspend fun ensureThreadForEntry(id: String): String {
        threadDao.findById(id)?.let { return it.id }
        friendDao.findById(id)?.let { friend ->
            return privateThreadFor(friend)
        }
        return id
    }

    private suspend fun privateThreadFor(friend: com.aichat.app.data.local.FriendEntity): String {
        threadDao.findPrivateByFriend(friend.id)?.let { return it.id }
        val now = System.currentTimeMillis()
        val thread = ThreadEntity(
            id = UUID.randomUUID().toString(),
            type = "PRIVATE",
            friendId = friend.id,
            title = friend.name,
            lastMessagePreview = null,
            lastMessageAt = now,
            createdAt = now,
        )
        threadDao.upsert(thread)
        return thread.id
    }

    suspend fun listMessages(threadId: String): List<Message> = messageDao.listByThread(threadId).map { it.toDomain() }

    suspend fun listMessageEntities(threadId: String): List<MessageEntity> = messageDao.listByThread(threadId)

    suspend fun summary(threadId: String): String? = threadDao.findById(threadId)?.summary

    suspend fun summaryCursor(threadId: String): String? = threadDao.findById(threadId)?.compressedUpToMessageId

    suspend fun appendUserMessage(threadId: String, content: String): Message {
        val now = System.currentTimeMillis()
        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            threadId = threadId,
            senderType = MessageSender.USER.name,
            senderFriendId = null,
            content = content,
            status = MessageStatus.COMPLETE.name,
            createdAt = now,
        )
        messageDao.upsert(entity)
        threadDao.updateLastMessage(threadId, content.take(PREVIEW_LENGTH), now, incrementUnread = false)
        threadDao.markRead(threadId)
        return entity.toDomain()
    }

    suspend fun createPendingAssistant(
        threadId: String,
        friendId: String,
        model: String?,
    ): Message {
        val now = System.currentTimeMillis()
        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            threadId = threadId,
            senderType = MessageSender.FRIEND.name,
            senderFriendId = friendId,
            content = "",
            status = MessageStatus.STREAMING.name,
            model = model,
            createdAt = now,
        )
        messageDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun markComplete(messageId: String, content: String, reasoning: String?, finishReason: String?, usage: Pair<Int, Int>?) {
        val existing = messageDao.findById(messageId) ?: return
        messageDao.upsert(
            existing.copy(
                content = content,
                reasoningContent = reasoning,
                status = if (finishReason == null && content.isEmpty()) MessageStatus.ERROR.name else MessageStatus.COMPLETE.name,
                promptTokens = usage?.first,
                completionTokens = usage?.second,
                errorMessage = if (finishReason == null && content.isEmpty()) "模型没有返回内容" else null,
            )
        )
    }

    suspend fun markStopped(messageId: String, content: String, reasoning: String?) {
        val existing = messageDao.findById(messageId) ?: return
        messageDao.upsert(existing.copy(content = content, reasoningContent = reasoning, status = MessageStatus.STOPPED.name))
    }

    suspend fun markError(messageId: String, content: String, reasoning: String?, error: String) {
        val existing = messageDao.findById(messageId) ?: return
        messageDao.upsert(existing.copy(content = content, reasoningContent = reasoning, status = MessageStatus.ERROR.name, errorMessage = error))
    }

    suspend fun updateUserMessage(messageId: String, content: String) {
        val existing = messageDao.findById(messageId) ?: return
        messageDao.upsert(existing.copy(content = content))
        refreshPreview(existing.threadId)
    }

    suspend fun deleteMessage(messageId: String, threadId: String) {
        messageDao.delete(messageId)
        refreshPreview(threadId)
    }

    suspend fun clearThread(threadId: String) {
        messageDao.deleteByThread(threadId)
        threadDao.updateLastMessage(threadId, "", System.currentTimeMillis(), incrementUnread = false)
        threadDao.markRead(threadId)
        // 清空后旧摘要与压缩游标都不再有意义，一并清除。
        threadDao.setSummaryWithCursor(threadId, "", null)
    }

    suspend fun setPinned(threadId: String, pinned: Boolean) = threadDao.setPinned(threadId, pinned)
    suspend fun setMuted(threadId: String, muted: Boolean) = threadDao.setMuted(threadId, muted)
    suspend fun markRead(threadId: String) = threadDao.markRead(threadId)
    suspend fun setSummary(threadId: String, summary: String) = threadDao.setSummary(threadId, summary)

    suspend fun setSummaryWithCursor(threadId: String, summary: String, cursor: String?) =
        threadDao.setSummaryWithCursor(threadId, summary, cursor)
    suspend fun setTitle(threadId: String, title: String) = threadDao.setTitle(threadId, title)

    private suspend fun refreshPreview(threadId: String) {
        val list = messageDao.listByThread(threadId)
        val last = list.lastOrNull()
        if (last == null) {
            threadDao.updateLastMessage(threadId, "", System.currentTimeMillis(), incrementUnread = false)
        } else {
            threadDao.updateLastMessage(threadId, last.content.take(PREVIEW_LENGTH), last.createdAt, incrementUnread = false)
        }
    }

    // ---- 一次性非流式补全，用于标题生成与摘要 ----

    /**
     * 收集一次非流式补全的完整文本。失败（StreamEvent.Failed / 无内容 / 异常）时返回 failure，
     * 不再把错误静默成 null，调用方可以区分「模型调用成功但返回空」和「请求失败」。
     */
    suspend fun completeOnce(
        runtime: ProviderRuntime,
        model: String,
        messages: List<com.aichat.app.domain.model.ChatMessage>,
    ): Result<String> {
        val request = ChatRequest(model = model, messages = messages, temperature = 0.3f, maxTokens = 200, stream = false)
        return collectCompletion(llmGateway.streamChat(runtime, request))
    }

    // ---- 供聊天 ViewModel 使用：解析渠道与运行时 ----

    suspend fun resolveRuntime(friend: Friend): RuntimeResolution {
        val providerId = friend.providerId
        val provider = providerId?.let { providerRepository.get(it) }
            ?: providerRepository.findFirstEnabled()
            ?: return RuntimeResolution.Error("还没有配置模型渠道，请到「我 → 模型渠道」添加")
        if (!provider.isEnabled) return RuntimeResolution.Error("渠道「${provider.name}」已停用")
        val key = providerRepository.apiKey(provider.id)
            ?: return RuntimeResolution.Error("渠道「${provider.name}」缺少 API Key")
        val model = friend.model?.takeIf { it.isNotBlank() }
            ?: provider.defaultModel?.takeIf { it.isNotBlank() }
            ?: provider.modelIds.firstOrNull()
            ?: return RuntimeResolution.Error("请先为好友或渠道选择模型")
        return RuntimeResolution.Ready(ProviderRuntime(provider.type, provider.baseUrl, key), model)
    }

    suspend fun friend(threadId: String): Friend? {
        val thread = threadDao.findById(threadId) ?: return null
        val friendId = thread.friendId ?: return null
        return friendDao.findById(friendId)?.toDomain()
    }

    sealed interface RuntimeResolution {
        data class Ready(val runtime: ProviderRuntime, val model: String) : RuntimeResolution
        data class Error(val message: String) : RuntimeResolution
    }

    private fun ThreadEntity.toDomain() = ChatThread(
        id = id, type = type, friendId = friendId, title = title,
        lastMessagePreview = lastMessagePreview, lastMessageAt = lastMessageAt,
        pinned = pinned, muted = muted, unreadCount = unreadCount,
        summary = summary, compressedUpToMessageId = compressedUpToMessageId, createdAt = createdAt,
    )

    private fun MessageEntity.toDomain() = Message(
        id = id, threadId = threadId, senderType = MessageSender.fromName(senderType),
        senderFriendId = senderFriendId, contentType = contentType, content = content,
        attachmentsJson = attachmentsJson, reasoningContent = reasoningContent,
        status = MessageStatus.fromName(status), model = model, errorMessage = errorMessage,
        promptTokens = promptTokens, completionTokens = completionTokens, createdAt = createdAt,
    )

    private companion object {
        const val PREVIEW_LENGTH = 60
    }
}

/**
 * 把流式事件收集成一次完整文本：遇 Failed 或异常返回 failure，没有任何文本也视为失败。
 * 独立成顶层函数便于不依赖 Android 做单元测试。
 */
internal suspend fun collectCompletion(events: kotlinx.coroutines.flow.Flow<StreamEvent>): Result<String> {
    val sb = StringBuilder()
    var failure: String? = null
    runCatching {
        events.collect { event ->
            when (event) {
                is StreamEvent.ContentDelta -> sb.append(event.text)
                is StreamEvent.Failed -> failure = event.message
                else -> Unit
            }
        }
    }.onFailure { e ->
        if (e is kotlinx.coroutines.CancellationException) throw e
        failure = e.message ?: "请求失败：${e.javaClass.simpleName}"
    }
    failure?.let { return Result.failure(IllegalStateException(it)) }
    val text = sb.toString().trim()
    if (text.isEmpty()) return Result.failure(IllegalStateException("模型没有返回内容"))
    return Result.success(text)
}
