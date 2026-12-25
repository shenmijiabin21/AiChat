package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.data.local.ModelConfigDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import com.aichat.app.data.local.TransactionRunner
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.remote.ProviderRuntime
import com.aichat.app.data.remote.RemoteResult
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatThread
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.ModelConfig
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
    private val modelConfigDao: ModelConfigDao,
    private val tx: TransactionRunner,
) {
    val threads: Flow<List<ChatThread>> = threadDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun messages(threadId: String): Flow<List<Message>> =
        messageDao.observeByThread(threadId).map { list -> list.map { it.toDomain() } }

    suspend fun thread(threadId: String): ChatThread? = threadDao.findById(threadId)?.toDomain()

    /**
     * 聊天页入口参数解析：先按 threadId 找，找不到再按 friendId 找私聊线程；
     * 若朋友存在但还没有线程，则创建。两边都找不到时返回 null（避免写入孤儿消息）。
     */
    suspend fun ensureThreadForEntry(id: String): String? {
        if (id.isBlank()) return null
        threadDao.findById(id)?.let { return it.id }
        friendDao.findById(id)?.let { friend ->
            return privateThreadFor(friend)
        }
        return null
    }

    /** 私聊主会话创建事务化：并发进入时先查后建在同一事务内，避免重复线程。 */
    private suspend fun privateThreadFor(friend: com.aichat.app.data.local.FriendEntity): String = tx.run {
        threadDao.findPrivateByFriend(friend.id)?.let { return@run it.id }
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
        thread.id
    }

    suspend fun listMessages(threadId: String): List<Message> = messageDao.listByThread(threadId).map { it.toDomain() }

    suspend fun listMessageEntities(threadId: String): List<MessageEntity> = messageDao.listByThread(threadId)

    /** 流式检查点：把已生成内容写入 STREAMING 消息，不改变终态；返回是否写入成功。 */
    suspend fun checkpointStreaming(messageId: String, content: String, reasoning: String?): Boolean =
        messageDao.updateStreamingCheckpoint(messageId, content, reasoning, System.currentTimeMillis()) > 0

    /**
     * 上下文用历史：游标有效时只返回游标之后的有限条消息（不含已摘要覆盖的部分）；
     * 游标不存在时返回最近的 [limit] 条。游标不在历史中（旧消息被删/编辑）时返回 null，
     * 调用方应作废旧摘要后按无游标重建上下文。
     */
    suspend fun contextHistory(threadId: String, cursorId: String?, limit: Int): List<MessageEntity>? {
        if (cursorId == null) return messageDao.listRecentByThread(threadId, limit)
        if (messageDao.existsInThread(cursorId, threadId) == 0) return null
        return messageDao.listAfterCursor(threadId, cursorId).takeLast(limit)
    }

    suspend fun summary(threadId: String): String? = threadDao.findById(threadId)?.summary

    suspend fun summaryCursor(threadId: String): String? = threadDao.findById(threadId)?.compressedUpToMessageId

    suspend fun summaryModel(threadId: String): Pair<String?, String?>? {
        val thread = threadDao.findById(threadId) ?: return null
        if (thread.summaryProviderId == null && thread.summaryModel == null) return null
        return thread.summaryProviderId to thread.summaryModel
    }

    suspend fun setSummaryModel(threadId: String, providerId: String?, model: String?) =
        threadDao.setSummaryModel(threadId, providerId, model)

    /** 追加用户消息：校验会话存在；同一事务内写消息并更新预览/已读。 */
    suspend fun appendUserMessage(threadId: String, content: String): Result<Message> = tx.run {
        val thread = threadDao.findById(threadId)
            ?: return@run Result.failure(IllegalStateException("会话不存在：$threadId"))
        val now = System.currentTimeMillis()
        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            threadId = threadId,
            senderType = MessageSender.USER.name,
            senderFriendId = null,
            content = content,
            status = MessageStatus.COMPLETE.name,
            createdAt = now,
            updatedAt = now,
        )
        messageDao.upsert(entity)
        threadDao.updatePreviewAndUnread(threadId, content.take(PreviewPolicy.PREVIEW_LENGTH), now, incrementUnread = false)
        threadDao.markRead(thread.id)
        Result.success(entity.toDomain())
    }

    suspend fun createPendingAssistant(
        threadId: String,
        friendId: String,
        model: String?,
        requestId: String? = null,
    ): Message? = tx.run {
        if (threadDao.findById(threadId) == null) return@run null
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
            requestId = requestId,
            updatedAt = now,
        )
        messageDao.upsert(entity)
        entity.toDomain()
    }

    /**
     * 统一终态写入：消息终态 + 会话预览/未读在同一事务内完成。
     * 只有当前仍为 STREAMING 且 requestId 匹配时才成功收尾一次；
     * 空回复（无内容）不会覆盖已有有效预览。
     * 返回是否真正进入了终态。
     */
    suspend fun settleReply(
        messageId: String,
        requestId: String?,
        content: String,
        reasoning: String?,
        status: MessageStatus,
        errorMessage: String?,
        finishReason: String?,
        usage: Pair<Int, Int>?,
        threadVisibleInForeground: Boolean,
    ): Boolean = tx.run {
        val existing = messageDao.findById(messageId) ?: return@run false
        val now = System.currentTimeMillis()
        val settled = messageDao.settleIfStreaming(
            id = messageId,
            requestId = requestId,
            content = content,
            reasoning = reasoning,
            status = status.name,
            errorMessage = errorMessage,
            promptTokens = usage?.first,
            completionTokens = usage?.second,
            updatedAt = now,
        )
        if (settled == 0) return@run false
        val updated = existing.copy(
            content = content,
            reasoningContent = reasoning,
            status = status.name,
            errorMessage = errorMessage,
            promptTokens = usage?.first,
            completionTokens = usage?.second,
            updatedAt = now,
        )
        applyPreviewAndUnread(updated, threadVisibleInForeground)
        true
    }

    suspend fun markComplete(
        messageId: String,
        requestId: String?,
        content: String,
        reasoning: String?,
        finishReason: String?,
        usage: Pair<Int, Int>?,
        threadVisibleInForeground: Boolean,
    ): Boolean {
        val isEmpty = content.isEmpty() && finishReason == null
        return settleReply(
            messageId = messageId,
            requestId = requestId,
            content = content,
            reasoning = reasoning,
            status = if (isEmpty) MessageStatus.ERROR else MessageStatus.COMPLETE,
            errorMessage = if (isEmpty) "模型没有返回内容" else null,
            finishReason = finishReason,
            usage = usage,
            threadVisibleInForeground = threadVisibleInForeground,
        )
    }

    suspend fun markStopped(
        messageId: String,
        requestId: String?,
        content: String,
        reasoning: String?,
        threadVisibleInForeground: Boolean,
    ): Boolean = settleReply(messageId, requestId, content, reasoning, MessageStatus.STOPPED, null, null, null, threadVisibleInForeground)

    suspend fun markError(
        messageId: String,
        requestId: String?,
        content: String,
        reasoning: String?,
        error: String,
        threadVisibleInForeground: Boolean,
    ): Boolean = settleReply(messageId, requestId, content, reasoning, MessageStatus.ERROR, error, null, null, threadVisibleInForeground)

    suspend fun markInterrupted(messageId: String, requestId: String?): Boolean = settleReply(
        messageId = messageId,
        requestId = requestId,
        content = messageDao.findById(messageId)?.content.orEmpty(),
        reasoning = messageDao.findById(messageId)?.reasoningContent,
        status = MessageStatus.INTERRUPTED,
        errorMessage = "生成被中断，可手动重试",
        finishReason = null,
        usage = null,
        threadVisibleInForeground = false,
    )

    /**
     * 启动时调用：把遗留的 STREAMING 回复统一标记为 INTERRUPTED（保留检查点已写入的内容），
     * 并重建受影响会话的预览。返回处理条数。
     */
    suspend fun recoverInterruptedStreaming(): Int = tx.run {
        val now = System.currentTimeMillis()
        val affected = messageDao.listAll().filter { it.status == MessageStatus.STREAMING.name }
        affected.forEach { message ->
            messageDao.settleIfStreaming(
                id = message.id,
                requestId = null,
                content = message.content,
                reasoning = message.reasoningContent,
                status = MessageStatus.INTERRUPTED.name,
                errorMessage = message.errorMessage ?: "应用已退出，生成被中断",
                promptTokens = null,
                completionTokens = null,
                updatedAt = now,
            )
        }
        affected.map { it.threadId }.distinct().forEach { threadId ->
            rebuildPreview(threadId)
            // 被中断的回复可能落在已压缩范围之后：摘要游标保持不动，后续由增量摘要补上。
        }
        affected.size
    }

    suspend fun updateUserMessage(messageId: String, content: String) {
        tx.run {
            val existing = messageDao.findById(messageId) ?: return@run
            val cursor = threadDao.findById(existing.threadId)?.compressedUpToMessageId
            val inCompressed = messageDao.isInCompressedRange(existing.threadId, messageId, cursor) > 0
            messageDao.upsert(existing.copy(content = content, updatedAt = System.currentTimeMillis()))
            // 编辑了已被摘要覆盖的旧消息：旧摘要与游标失效，避免陈旧事实继续进入上下文。
            if (inCompressed) threadDao.clearSummary(existing.threadId)
            rebuildPreview(existing.threadId)
        }
    }

    suspend fun deleteMessage(messageId: String, threadId: String) {
        tx.run {
            val existing = messageDao.findById(messageId)
            val cursor = threadDao.findById(threadId)?.compressedUpToMessageId
            val inCompressed = existing != null && messageDao.isInCompressedRange(threadId, messageId, cursor) > 0
            messageDao.delete(messageId)
            if (inCompressed) threadDao.clearSummary(threadId)
            rebuildPreview(threadId)
        }
    }

    /** 统一重建预览与未读：空会话清零未读；有消息时取有效最后一条。 */
    private suspend fun rebuildPreview(threadId: String) {
        val last = messageDao.lastSettledByThread(threadId)
        val preview = PreviewPolicy.previewTextOrEmpty(last)
        val at = last?.let { if (it.updatedAt > 0) it.updatedAt else it.createdAt } ?: System.currentTimeMillis()
        val keepUnread = false
        threadDao.updatePreviewAndUnread(threadId, preview, at, incrementUnread = keepUnread)
    }

    private suspend fun applyPreviewAndUnread(message: MessageEntity, threadVisibleInForeground: Boolean) {
        val thread = threadDao.findById(message.threadId) ?: return
        val incrementUnread = PreviewPolicy.shouldIncrementUnread(message, threadVisibleInForeground)
        val effective = PreviewPolicy.isEffectivePreview(message)
        val at = message.updatedAt.takeIf { it > 0 } ?: message.createdAt
        if (effective) {
            threadDao.updatePreviewAndUnread(
                threadId = message.threadId,
                preview = PreviewPolicy.previewOf(message) ?: "",
                at = at,
                incrementUnread = incrementUnread,
            )
        } else {
            // 空错误占位不覆盖有效预览，只更新时间并清掉已读状态或累加未读（由上层决定）。
            val preview = thread.lastMessagePreview.orEmpty()
            val safeAt = maxOf(thread.lastMessageAt, at)
            threadDao.updatePreviewAndUnread(message.threadId, preview, safeAt, incrementUnread = incrementUnread)
        }
    }

    suspend fun clearThread(threadId: String) {
        tx.run {
            messageDao.deleteByThread(threadId)
            threadDao.updatePreviewAndUnread(threadId, "", System.currentTimeMillis(), incrementUnread = false)
            threadDao.markRead(threadId)
            // 清空后旧摘要与压缩游标都不再有意义，一并清除。
            threadDao.clearSummary(threadId)
        }
    }

    suspend fun setPinned(threadId: String, pinned: Boolean) = threadDao.setPinned(threadId, pinned)
    suspend fun setMuted(threadId: String, muted: Boolean) = threadDao.setMuted(threadId, muted)
    suspend fun markRead(threadId: String) = threadDao.markRead(threadId)
    suspend fun setSummary(threadId: String, summary: String) = threadDao.setSummary(threadId, summary)

    suspend fun setSummaryWithCursor(threadId: String, summary: String, cursor: String?) =
        threadDao.setSummaryWithCursor(threadId, summary, cursor)

    suspend fun setTitle(threadId: String, title: String) = threadDao.setTitle(threadId, title)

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
        val runtime = ProviderRuntime(provider.type, provider.baseUrl, key, allowCleartext = provider.allowCleartext)
        return RuntimeResolution.Ready(runtime, model, provider.id)
    }

    /** 解析显式指定的渠道 + 模型（群聊专用摘要模型等）；渠道缺失或停用时回退为空。 */
    suspend fun resolveRuntime(providerId: String?, model: String?): RuntimeResolution.Ready? {
        val provider = providerId?.takeIf { it.isNotBlank() }?.let { providerRepository.get(it) } ?: return null
        if (!provider.isEnabled) return null
        val key = providerRepository.apiKey(provider.id) ?: return null
        val resolvedModel = model?.takeIf { it.isNotBlank() }
            ?: provider.defaultModel?.takeIf { it.isNotBlank() }
            ?: provider.modelIds.firstOrNull()
            ?: return null
        return RuntimeResolution.Ready(
            ProviderRuntime(provider.type, provider.baseUrl, key, allowCleartext = provider.allowCleartext),
            resolvedModel,
            provider.id,
        )
    }

    suspend fun modelConfig(providerId: String?, modelId: String?): ModelConfig? {
        if (providerId.isNullOrBlank() || modelId.isNullOrBlank()) return null
        return modelConfigDao.find(providerId, modelId)?.toDomain()
    }

    suspend fun friend(threadId: String): Friend? {
        val thread = threadDao.findById(threadId) ?: return null
        val friendId = thread.friendId ?: return null
        return friendDao.findById(friendId)?.toDomain()
    }

    suspend fun ownerFriendIds(threadId: String): List<String> {
        val thread = threadDao.findById(threadId) ?: return emptyList()
        return listOfNotNull(thread.friendId)
    }

    suspend fun friendById(friendId: String): Friend? = friendDao.findById(friendId)?.toDomain()

    sealed interface RuntimeResolution {
        data class Ready(val runtime: ProviderRuntime, val model: String, val providerId: String? = null) : RuntimeResolution
        data class Error(val message: String) : RuntimeResolution
    }

    private fun ThreadEntity.toDomain() = ChatThread(
        id = id, type = type, friendId = friendId, title = title,
        lastMessagePreview = lastMessagePreview, lastMessageAt = lastMessageAt,
        pinned = pinned, muted = muted, unreadCount = unreadCount,
        summary = summary, compressedUpToMessageId = compressedUpToMessageId, createdAt = createdAt,
        summaryProviderId = summaryProviderId, summaryModel = summaryModel,
    )

    private fun MessageEntity.toDomain() = Message(
        id = id, threadId = threadId, senderType = MessageSender.fromName(senderType),
        senderFriendId = senderFriendId, contentType = contentType, content = content,
        attachmentsJson = attachmentsJson, reasoningContent = reasoningContent,
        status = MessageStatus.fromName(status), model = model, errorMessage = errorMessage,
        promptTokens = promptTokens, completionTokens = completionTokens, createdAt = createdAt,
        requestId = requestId, updatedAt = updatedAt,
    )

    private fun com.aichat.app.data.local.ModelConfigEntity.toDomain() = ModelConfig(
        providerId = providerId,
        modelId = modelId,
        contextWindow = contextWindow,
        maxOutputTokens = maxOutputTokens,
        supportsVision = supportsVision,
        supportsReasoning = supportsReasoning,
        supportsTools = supportsTools,
        supportsStreaming = supportsStreaming,
        updatedAt = updatedAt,
    )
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
