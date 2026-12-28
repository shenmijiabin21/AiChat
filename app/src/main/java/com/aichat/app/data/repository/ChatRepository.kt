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
import com.aichat.app.domain.chat.MessageVersioning
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatThread
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageAttachment
import com.aichat.app.domain.model.MessageContentType
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.ModelConfig
import com.aichat.app.domain.model.PendingAttachment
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
    private val favoriteDao: com.aichat.app.data.local.FavoriteDao = com.aichat.app.data.local.FavoriteDaoStub,
    private val tx: TransactionRunner,
    private val attachmentDao: com.aichat.app.data.local.AttachmentDao = com.aichat.app.data.local.AttachmentDaoStub,
    private val attachmentStore: com.aichat.app.data.attachment.AttachmentStore? = null,
    private val messageCardRepository: MessageCardRepository? = null,
) {
    val threads: Flow<List<ChatThread>> = threadDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun messages(threadId: String): Flow<List<Message>> =
        messageDao.observeByThread(threadId).map { list ->
            val attachments = attachmentDao.listByMessages(list.map { it.id }).groupBy { it.messageId }
            val cards = messageCardRepository?.cardsForMessages(list.map { it.id }).orEmpty()
            list.map { entity -> entity.toDomain(attachments[entity.id].orEmpty(), cards[entity.id].orEmpty()) }
        }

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
            kind = com.aichat.app.domain.model.ThreadKind.PRIMARY,
            updatedAt = now,
        )
        threadDao.upsert(thread)
        thread.id
    }

    // ---- 话题（P1-01） ----

    /** 为好友创建独立话题：拥有单独历史、摘要与草稿；默认共享好友记忆。 */
    suspend fun createTopic(friendId: String, title: String = "新话题"): String? = tx.run {
        val parent = threadDao.findPrivateByFriend(friendId) ?: return@run null
        val now = System.currentTimeMillis()
        val entity = ThreadEntity(
            id = UUID.randomUUID().toString(),
            type = "PRIVATE",
            friendId = friendId,
            title = title.trim().ifBlank { "新话题" },
            lastMessagePreview = null,
            lastMessageAt = now,
            createdAt = now,
            kind = com.aichat.app.domain.model.ThreadKind.TOPIC,
            parentThreadId = parent.id,
            shareMemories = true,
            updatedAt = now,
        )
        threadDao.upsert(entity)
        entity.id
    }

    suspend fun topics(parentThreadId: String, includeArchived: Boolean = true): List<ChatThread> =
        threadDao.listTopicsIncludingArchived(parentThreadId).map { it.toDomain() }

    suspend fun renameThread(threadId: String, title: String) {
        val clean = title.trim()
        if (clean.isNotBlank()) threadDao.setTitle(threadId, clean)
    }

    suspend fun setArchived(threadId: String, archived: Boolean) = threadDao.setArchived(threadId, archived)

    suspend fun setShareMemories(threadId: String, share: Boolean) = threadDao.setShareMemories(threadId, share)

    suspend fun setDraft(threadId: String, draft: String?) =
        threadDao.setDraft(threadId, draft?.takeIf { it.isNotEmpty() })

    suspend fun draft(threadId: String): String? = threadDao.findById(threadId)?.draft

    suspend fun setBackgroundRef(threadId: String, ref: String?) = threadDao.setBackgroundRef(threadId, ref)

    suspend fun setAccentColor(threadId: String, color: Int?) = threadDao.setAccentColor(threadId, color)

    suspend fun setIncludeHistoryImages(threadId: String, include: Boolean) =
        threadDao.setIncludeHistoryImages(threadId, include)

    /** 删除话题：清空其消息、收藏、附件与话题本身（主私聊与群聊不走此路径）。 */
    suspend fun deleteTopic(threadId: String) = tx.run {
        val thread = threadDao.findById(threadId) ?: return@run
        if (thread.kind != com.aichat.app.domain.model.ThreadKind.TOPIC) return@run
        val attachmentPaths = attachmentDao.pathsByThread(threadId)
        attachmentDao.deleteByThread(threadId)
        messageCardRepository?.deleteByThread(threadId)
        messageDao.deleteByThread(threadId)
        favoriteDao.deleteByThread(threadId)
        threadDao.delete(threadId)
        // 事务提交后再清理文件，避免回滚时误删仍被引用的图片。
        attachmentPaths.forEach { attachmentStore?.delete(it) }
    }

    /**
     * 好友被删时清理其全部私聊线程与话题（主私聊 + TOPIC）的消息/收藏/附件；
     * 返回被清理的线程 id 列表，便于调用方清理各自独立背景等资源。
     */
    suspend fun deleteFriendThreads(friendId: String): List<String> = tx.run {
        val threads = threadDao.listByFriend(friendId)
        threads.forEach { thread ->
            val attachmentPaths = attachmentDao.pathsByThread(thread.id)
            attachmentDao.deleteByThread(thread.id)
            messageCardRepository?.deleteByThread(thread.id)
            messageDao.deleteByThread(thread.id)
            favoriteDao.deleteByThread(thread.id)
            threadDao.delete(thread.id)
            attachmentPaths.forEach { attachmentStore?.delete(it) }
        }
        threads.map { it.id }
    }

    /** 长会话分页：取 beforeRowid（null 表示最新）之前的一页消息，按时间升序返回。 */
    suspend fun pageMessages(threadId: String, beforeRowId: Long?, limit: Int = 40): List<Message> =
        messageDao.listPageBefore(threadId, beforeRowId, limit).map { it.toDomain() }

    /** 消息的 rowid（用于分页游标与定位跳转）；不存在返回 null。 */
    suspend fun rowIdOf(messageId: String): Long? = messageDao.rowIdOf(messageId)

    suspend fun listMessages(threadId: String): List<Message> {
        val entities = messageDao.listByThread(threadId)
        val cards = messageCardRepository?.cardsForMessages(entities.map { it.id }).orEmpty()
        return entities.map { it.toDomain(attachmentDao.listByMessage(it.id), cards[it.id].orEmpty()) }
    }

    suspend fun listMessageEntities(threadId: String): List<MessageEntity> = messageDao.listByThread(threadId)

    /** 读取一条消息的全部附件元数据。 */
    suspend fun attachmentsFor(messageId: String) = attachmentDao.listByMessage(messageId)

    /** 读取多条消息的附件元数据，按消息分组。 */
    suspend fun attachmentsFor(messageIds: Collection<String>): Map<String, List<com.aichat.app.data.local.AttachmentEntity>> {
        if (messageIds.isEmpty()) return emptyMap()
        return attachmentDao.listByMessages(messageIds.toList()).groupBy { it.messageId }
    }

    /** 把附件元数据与私有文件字节组装成请求内容块。 */
    fun loadAttachmentBytes(attachments: List<com.aichat.app.data.local.AttachmentEntity>): List<com.aichat.app.domain.prompt.MessageContentCodec.AttachmentBytes> =
        attachments.mapNotNull { entity ->
            val bytes = attachmentStore?.readBytes(entity.filePath)
            com.aichat.app.domain.prompt.MessageContentCodec.AttachmentBytes(entity.mimeType, entity.filePath, bytes)
        }

    /** 当前模型是否已明确配置为支持图片输入；null/false 均视为不可发送图片。 */
    suspend fun visionGate(providerId: String?, modelId: String?): com.aichat.app.domain.model.VisionGate =
        com.aichat.app.domain.model.ModelConfig.visionGate(modelConfig(providerId, modelId))

    /** 流式检查点：把已生成内容写入 STREAMING 消息，不改变终态；返回是否写入成功。 */
    suspend fun checkpointStreaming(messageId: String, content: String, reasoning: String?): Boolean =
        messageDao.updateStreamingCheckpoint(messageId, content, reasoning, System.currentTimeMillis()) > 0

    /**
     * 上下文用历史：游标有效时只返回游标之后的有限条消息（不含已摘要覆盖的部分）；
     * 游标不存在时返回最近的 [limit] 条。游标不在历史中（旧消息被删/编辑）时返回 null，
     * 调用方应作废旧摘要后按无游标重建上下文。
     */
    suspend fun contextHistory(threadId: String, cursorId: String?, limit: Int): List<MessageEntity>? {
        if (cursorId == null) {
            return MessageVersioning.activeMessages(messageDao.listRecentByThread(threadId, limit))
        }
        if (messageDao.existsInThread(cursorId, threadId) == 0) return null
        return MessageVersioning.activeMessages(messageDao.listAfterCursor(threadId, cursorId)).takeLast(limit)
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

    /** 追加用户消息：校验会话存在；同一事务内写消息、附件并更新预览/已读。用户消息自成版本组。 */
    suspend fun appendUserMessage(
        threadId: String,
        content: String,
        quoteMessageId: String? = null,
        attachments: List<PendingAttachment> = emptyList(),
    ): Result<Message> = tx.run {
        val thread = threadDao.findById(threadId)
            ?: return@run Result.failure(IllegalStateException("会话不存在：$threadId"))
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val contentType = MessageContentType.of(content, attachments.size).name
        val entity = MessageEntity(
            id = id,
            threadId = threadId,
            senderType = MessageSender.USER.name,
            senderFriendId = null,
            contentType = contentType,
            content = content,
            status = MessageStatus.COMPLETE.name,
            createdAt = now,
            updatedAt = now,
            replyGroupId = MessageVersioning.groupIdForUserMessage(id),
            variantIndex = 0,
            activeVersion = true,
            quoteMessageId = quoteMessageId,
        )
        messageDao.upsert(entity)
        val saved = attachments.mapIndexed { index, pending ->
            com.aichat.app.data.local.AttachmentEntity(
                id = pending.id,
                messageId = id,
                mimeType = pending.mimeType,
                filePath = pending.filePath,
                width = pending.width,
                height = pending.height,
                sizeBytes = pending.sizeBytes,
                status = "READY",
                createdAt = now + index,
            )
        }
        if (saved.isNotEmpty()) attachmentDao.upsertAll(saved)
        val preview = PreviewPolicy.previewOf(entity) ?: "[图片]"
        threadDao.updatePreviewAndUnread(threadId, preview, now, incrementUnread = false)
        threadDao.markRead(thread.id)
        Result.success(entity.toDomain(saved))
    }

    suspend fun createPendingAssistant(
        threadId: String,
        friendId: String,
        model: String?,
        requestId: String? = null,
        replyGroupId: String? = null,
    ): Message? = tx.run {
        if (threadDao.findById(threadId) == null) return@run null
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val groupId = replyGroupId ?: latestUserGroupId(threadId) ?: id
        val existingVariants = messageDao.listGroupBySenderAndFriend(groupId, MessageSender.FRIEND.name, friendId)
        val nextIndex = MessageVersioning.nextVariantIndex(existingVariants)
        // 同组已有回复：新回复成为活跃版本，旧回复保留但不再进入上下文；没有回复时直接活跃。
        if (existingVariants.isNotEmpty()) messageDao.setActiveVariant(groupId, id)
        val entity = MessageEntity(
            id = id,
            threadId = threadId,
            senderType = MessageSender.FRIEND.name,
            senderFriendId = friendId,
            content = "",
            status = MessageStatus.STREAMING.name,
            model = model,
            createdAt = now,
            requestId = requestId,
            updatedAt = now,
            replyGroupId = groupId,
            variantIndex = nextIndex,
            activeVersion = true,
        )
        messageDao.upsert(entity)
        entity.toDomain()
    }

    /** 当前会话最后一条用户消息所属的回复组（`createPendingAssistant` 未显式指定时使用）。 */
    private suspend fun latestUserGroupId(threadId: String): String? =
        messageDao.listByThread(threadId).lastOrNull { it.senderType == MessageSender.USER.name }
            ?.let { it.replyGroupId ?: it.id }

    /**
     * 编辑用户消息（P1-02 分支模型）：不删除后续历史，而是新建该用户消息的一个新版本并设为活跃；
     * 旧版本及其后续回复保留，可切换回看。新版本成为最新一轮，随后由调用方触发重新生成回复。
     */
    suspend fun createEditedUserVariant(threadId: String, original: MessageEntity, content: String): Message = tx.run {
        val groupId = original.replyGroupId ?: original.id
        val group = messageDao.listGroupBySender(groupId, MessageSender.USER.name)
        val nextIndex = MessageVersioning.nextVariantIndex(group)
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val variant = original.copy(
            id = id,
            content = content,
            createdAt = now,
            updatedAt = now,
            status = MessageStatus.COMPLETE.name,
            replyGroupId = groupId,
            variantIndex = nextIndex,
            activeVersion = true,
        )
        messageDao.upsert(variant)
        messageDao.setActiveVariant(groupId, id)
        // 旧版本（及其后续回复）被新分支取代后不再进入上下文；保留在库中供切换查看。
        if (messageDao.existsInThread(groupId, threadId) > 0) {
            val cursor = threadDao.findById(threadId)?.compressedUpToMessageId
            if (messageDao.isInCompressedRange(threadId, groupId, cursor) > 0) threadDao.clearSummary(threadId)
        }
        rebuildPreview(threadId)
        variant.toDomain()
    }

    /**
     * 重新生成时保留原回答：为同一回复组新建一个活跃版本（原回答保留为旧版本），
     * 返回新变体序号。调用方随后用 createPendingAssistant(..., replyGroupId) 写入新回复。
     */
    suspend fun prepareRegenerateVariant(threadId: String): RegenerateTarget? = tx.run {
        val messages = messageDao.listByThread(threadId)
        val active = MessageVersioning.activeMessages(messages)
        val lastUser = active.lastOrNull { it.senderType == MessageSender.USER.name } ?: return@run null
        val groupId = lastUser.replyGroupId ?: lastUser.id
        val cursor = threadDao.findById(threadId)?.compressedUpToMessageId
        if (messageDao.isInCompressedRange(threadId, groupId, cursor) > 0) threadDao.clearSummary(threadId)
        RegenerateTarget(groupId = groupId, userMessage = lastUser)
    }

    data class RegenerateTarget(val groupId: String, val userMessage: MessageEntity)

    /** 切换回复组内的活跃版本（左右切换）；只在同一发送者类型的版本之间切换。返回是否成功。 */
    suspend fun switchVariant(messageId: String, direction: Int, threadId: String): Boolean = tx.run {
        val current = messageDao.findById(messageId) ?: return@run false
        val groupId = current.replyGroupId ?: current.id
        val group = messageDao.listGroupBySenderAndFriend(groupId, current.senderType, current.senderFriendId)
        val target = MessageVersioning.neighborVariant(group, messageId, direction) ?: return@run false
        messageDao.setActiveVariant(groupId, target.id)
        // 版本切换可能改变摘要覆盖范围内的内容，保守作废旧摘要。
        val cursor = threadDao.findById(threadId)?.compressedUpToMessageId
        if (cursor != null && messageDao.isInCompressedRange(threadId, target.id, cursor) > 0) {
            threadDao.clearSummary(threadId)
        }
        rebuildPreview(threadId)
        true
    }

    suspend fun activeVariantCount(messageId: String): Int {
        val message = messageDao.findById(messageId) ?: return 0
        val groupId = message.replyGroupId ?: message.id
        return messageDao.listGroupBySenderAndFriend(groupId, message.senderType, message.senderFriendId).size
    }

    /** 以消息为中心取出所在版本组（同发送者类型 + 同一发言成员）与位置，用于版本切换与控制显示。 */
    suspend fun variantPosition(messageId: String): Pair<Int, Int>? {
        val message = messageDao.findById(messageId) ?: return null
        val group = messageDao.listGroupBySenderAndFriend(message.replyGroupId ?: message.id, message.senderType, message.senderFriendId)
        val index = group.indexOfFirst { it.id == messageId }
        return if (index < 0) null else (index + 1) to group.size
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
        // 完成态的 AI 回复：解析受控卡片并从正文移除卡片代码块，避免原始 JSON 干扰阅读。
        var finalContent = content
        if (status == MessageStatus.COMPLETE && existing.senderType == MessageSender.FRIEND.name && messageCardRepository != null) {
            val ownerFriendId = existing.senderFriendId ?: threadDao.findById(existing.threadId)?.friendId
            finalContent = messageCardRepository.ingestFromAssistantMessage(messageId, content, ownerFriendId)
            if (finalContent != content) {
                messageDao.updateContent(messageId, finalContent, now)
            }
        }
        val updated = existing.copy(
            content = finalContent,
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
        val removedPaths = tx.run {
            val existing = messageDao.findById(messageId)
            val cursor = threadDao.findById(threadId)?.compressedUpToMessageId
            val inCompressed = existing != null && messageDao.isInCompressedRange(threadId, messageId, cursor) > 0
            val paths = attachmentDao.listByMessage(messageId).map { it.filePath }
            attachmentDao.deleteByMessage(messageId)
            messageCardRepository?.deleteByMessage(messageId)
            messageDao.delete(messageId)
            if (inCompressed) threadDao.clearSummary(threadId)
            rebuildPreview(threadId)
            paths
        }
        removedPaths.forEach { attachmentStore?.delete(it) }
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
        val removedPaths = tx.run {
            val paths = attachmentDao.pathsByThread(threadId)
            attachmentDao.deleteByThread(threadId)
            messageCardRepository?.deleteByThread(threadId)
            messageDao.deleteByThread(threadId)
            threadDao.updatePreviewAndUnread(threadId, "", System.currentTimeMillis(), incrementUnread = false)
            threadDao.markRead(threadId)
            // 清空后旧摘要与压缩游标都不再有意义，一并清除。
            threadDao.clearSummary(threadId)
            paths
        }
        removedPaths.forEach { attachmentStore?.delete(it) }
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

    /** 角色创建页 AI 辅助的一次性补全：沿用显式请求参数，不写任何消息/会话记录。 */
    suspend fun completeRequest(runtime: ProviderRuntime, request: ChatRequest): Result<String> =
        collectCompletion(llmGateway.streamChat(runtime, request))

    /** 角色创建页试聊：仅转发模型流式输出，不创建消息、不写会话、不更新记忆或业务记录。 */
    suspend fun streamTrial(
        runtime: ProviderRuntime,
        request: ChatRequest,
        onDelta: (String) -> Unit,
    ): Result<Unit> {
        var failure: String? = null
        runCatching {
            llmGateway.streamChat(runtime, request).collect { event ->
                when (event) {
                    is StreamEvent.ContentDelta -> onDelta(event.text)
                    is StreamEvent.Failed -> failure = event.message
                    else -> Unit
                }
            }
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            failure = e.message ?: "请求失败：${e.javaClass.simpleName}"
        }
        failure?.let { return Result.failure(IllegalStateException(it)) }
        return Result.success(Unit)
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
        kind = kind, parentThreadId = parentThreadId, archived = archived,
        shareMemories = shareMemories, draft = draft, backgroundRef = backgroundRef,
        accentColor = accentColor, updatedAt = updatedAt, maxReplyPerRound = maxReplyPerRound,
        includeHistoryImages = includeHistoryImages,
    )

    private fun MessageEntity.toDomain(
        attachments: List<com.aichat.app.data.local.AttachmentEntity> = emptyList(),
        cards: List<com.aichat.app.domain.card.MessageCard> = emptyList(),
    ) = Message(
        id = id, threadId = threadId, senderType = MessageSender.fromName(senderType),
        senderFriendId = senderFriendId, contentType = contentType, content = content,
        attachmentsJson = attachmentsJson, reasoningContent = reasoningContent,
        status = MessageStatus.fromName(status), model = model, errorMessage = errorMessage,
        promptTokens = promptTokens, completionTokens = completionTokens, createdAt = createdAt,
        requestId = requestId, updatedAt = updatedAt,
        replyGroupId = replyGroupId, variantIndex = variantIndex,
        activeVersion = activeVersion, quoteMessageId = quoteMessageId,
        attachments = attachments.map { it.toDomain() },
        cards = cards,
    )

    private fun com.aichat.app.data.local.AttachmentEntity.toDomain() = MessageAttachment(
        id = id, messageId = messageId, mimeType = mimeType, filePath = filePath,
        width = width, height = height, sizeBytes = sizeBytes, status = status,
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
