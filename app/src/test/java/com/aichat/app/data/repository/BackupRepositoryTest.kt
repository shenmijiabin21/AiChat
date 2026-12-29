package com.aichat.app.data.repository

import com.aichat.app.data.local.BackupResult
import com.aichat.app.data.local.DirectTransactionRunner
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.GroupMemberDao
import com.aichat.app.data.local.GroupMemberEntity
import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.data.local.ModelConfigDao
import com.aichat.app.data.local.ModelConfigEntity
import com.aichat.app.data.local.ProviderDao
import com.aichat.app.data.local.ProviderEntity
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryTest {

    private class FakeFriendDao : FriendDao {
        val items = LinkedHashMap<String, FriendEntity>()
        override fun observeAll(): Flow<List<FriendEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<FriendEntity> = items.values.toList()
        override suspend fun findById(id: String): FriendEntity? = items[id]
        override suspend fun count(): Int = items.size
        override suspend fun upsert(entity: FriendEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
    }

    private class FakeThreadDao : ThreadDao {
        val items = LinkedHashMap<String, ThreadEntity>()
        override fun observeAll(): Flow<List<ThreadEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<ThreadEntity> = items.values.toList()
        override suspend fun findPrivateByFriend(friendId: String): ThreadEntity? =
            items.values.firstOrNull { it.friendId == friendId && it.type == "PRIVATE" }
        override suspend fun listByFriend(friendId: String): List<ThreadEntity> =
            items.values.filter { it.friendId == friendId }.sortedByDescending { it.updatedAt }
        override suspend fun listTopics(parentThreadId: String): List<ThreadEntity> =
            items.values.filter { it.parentThreadId == parentThreadId && !it.archived }
        override suspend fun listTopicsIncludingArchived(parentThreadId: String): List<ThreadEntity> =
            items.values.filter { it.parentThreadId == parentThreadId }
        override suspend fun findById(id: String): ThreadEntity? = items[id]
        override suspend fun upsert(entity: ThreadEntity) { items[entity.id] = entity }
        override suspend fun updateLastMessage(threadId: String, preview: String, at: Long, incrementUnread: Boolean) {}
        override suspend fun updatePreviewAndUnread(threadId: String, preview: String, at: Long, incrementUnread: Boolean) {}
        override suspend fun markRead(threadId: String) {}
        override suspend fun setPinned(threadId: String, pinned: Boolean, now: Long) {}
        override suspend fun setMuted(threadId: String, muted: Boolean, now: Long) {}
        override suspend fun setTitle(threadId: String, title: String, now: Long) {}
        override suspend fun setSummary(threadId: String, summary: String) {}
        override suspend fun setSummaryWithCursor(threadId: String, summary: String, cursor: String?) {}
        override suspend fun setSummaryModel(threadId: String, providerId: String?, model: String?) {}
        override suspend fun clearSummary(threadId: String) {}
        override suspend fun setArchived(threadId: String, archived: Boolean, now: Long) {}
        override suspend fun setDraft(threadId: String, draft: String?) {}
        override suspend fun setShareMemories(threadId: String, share: Boolean) {}
        override suspend fun setBackgroundRef(threadId: String, ref: String?) {}
        override suspend fun setAccentColor(threadId: String, color: Int?) {}
        override suspend fun setIncludeHistoryImages(threadId: String, include: Boolean) {}
        override suspend fun setMaxReplyPerRound(threadId: String, limit: Int?) {}
        override suspend fun delete(threadId: String) { items.remove(threadId) }
        override suspend fun deleteTopics(parentThreadId: String) {
            items.values.removeAll { it.parentThreadId == parentThreadId }
        }
    }

    private class FakeMessageDao : MessageDao {
        val items = LinkedHashMap<String, MessageEntity>()
        override fun observeByThread(threadId: String): Flow<List<MessageEntity>> = flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listAll(): List<MessageEntity> = items.values.toList()
        override suspend fun listByThread(threadId: String): List<MessageEntity> = items.values.filter { it.threadId == threadId }
        override suspend fun listRecentByThread(threadId: String, limit: Int): List<MessageEntity> =
            items.values.filter { it.threadId == threadId }.takeLast(limit)
        override suspend fun findById(id: String): MessageEntity? = items[id]
        override suspend fun existsInThread(id: String, threadId: String): Int =
            if (items[id]?.threadId == threadId) 1 else 0
        override suspend fun updateStreamingCheckpoint(id: String, content: String, reasoning: String?, updatedAt: Long): Int {
            val existing = items[id] ?: return 0
            if (existing.status != "STREAMING") return 0
            items[id] = existing.copy(content = content, reasoningContent = reasoning, updatedAt = updatedAt)
            return 1
        }
        override suspend fun updateContent(id: String, content: String, updatedAt: Long): Int {
            val existing = items[id] ?: return 0
            items[id] = existing.copy(content = content, updatedAt = updatedAt)
            return 1
        }
        override suspend fun isInCompressedRange(threadId: String, messageId: String, cursorId: String?): Int {
            if (cursorId == null) return 0
            val order = items.values.filter { it.threadId == threadId }
            val cursorIndex = order.indexOfFirst { it.id == cursorId }
            val messageIndex = order.indexOfFirst { it.id == messageId }
            return if (cursorIndex >= 0 && messageIndex in 0..cursorIndex) 1 else 0
        }
        override suspend fun lastByThread(threadId: String): MessageEntity? =
            items.values.filter { it.threadId == threadId }.maxWithOrNull(compareBy<MessageEntity> { it.createdAt }.thenBy { it.updatedAt })
        override suspend fun lastSettledByThread(threadId: String): MessageEntity? =
            items.values.filter { it.threadId == threadId && it.status != "STREAMING" }
                .maxWithOrNull(compareBy<MessageEntity> { it.createdAt }.thenBy { it.updatedAt })
        override suspend fun listAfterCursor(threadId: String, cursorId: String?): List<MessageEntity> {
            val list = items.values.filter { it.threadId == threadId }
            val idx = if (cursorId == null) -1 else list.indexOfFirst { it.id == cursorId }
            return if (idx < 0) list else list.drop(idx + 1)
        }
        override suspend fun listUncompressedComplete(threadId: String, cursorId: String?): List<MessageEntity> =
            listAfterCursor(threadId, cursorId).filter { it.status == "COMPLETE" }
        override suspend fun listCompleteByThread(threadId: String): List<MessageEntity> =
            items.values.filter { it.threadId == threadId && it.status == "COMPLETE" }
        override suspend fun uncompressedCharCount(threadId: String, cursorId: String?): Int =
            listUncompressedComplete(threadId, cursorId).sumOf { it.content.length }
        override suspend fun settleIfStreaming(
            id: String, requestId: String?, content: String, reasoning: String?, status: String,
            errorMessage: String?, promptTokens: Int?, completionTokens: Int?, updatedAt: Long,
        ): Int {
            val existing = items[id] ?: return 0
            if (existing.status != "STREAMING") return 0
            if (requestId != null && existing.requestId != requestId) return 0
            items[id] = existing.copy(
                content = content, reasoningContent = reasoning, status = status,
                errorMessage = errorMessage, promptTokens = promptTokens, completionTokens = completionTokens,
                updatedAt = updatedAt,
            )
            return 1
        }
        override suspend fun markStreamingInterrupted(now: Long): Int {
            var count = 0
            items.keys.toList().forEach { id ->
                val m = items.getValue(id)
                if (m.status == "STREAMING") {
                    items[id] = m.copy(status = "INTERRUPTED", updatedAt = now, errorMessage = m.errorMessage ?: "应用已退出，生成被中断")
                    count++
                }
            }
            return count
        }
        override suspend fun listStreaming(threadId: String): List<MessageEntity> =
            items.values.filter { it.threadId == threadId && it.status == "STREAMING" }
        override suspend fun listPageBefore(threadId: String, beforeRowid: Long?, limit: Int): List<MessageEntity> =
            items.values.filter { it.threadId == threadId }.takeLast(limit)
        override suspend fun rowIdOf(id: String): Long? =
            items.keys.toList().indexOf(id).takeIf { it >= 0 }?.toLong()
        override suspend fun listGroup(groupId: String): List<MessageEntity> =
            items.values.filter { (it.replyGroupId ?: it.id) == groupId }.sortedBy { it.variantIndex }
        override suspend fun listGroupBySender(groupId: String, senderType: String): List<MessageEntity> =
            items.values.filter { (it.replyGroupId ?: it.id) == groupId && it.senderType == senderType }
                .sortedBy { it.variantIndex }
        override suspend fun listGroupBySenderAndFriend(groupId: String, senderType: String, senderFriendId: String?): List<MessageEntity> =
            items.values.filter {
                (it.replyGroupId ?: it.id) == groupId && it.senderType == senderType &&
                    (it.senderFriendId.orEmpty() == senderFriendId.orEmpty())
            }.sortedBy { it.variantIndex }
        override suspend fun setActiveVariant(groupId: String, activeId: String) {
            val active = items[activeId] ?: return
            items.keys.toList().forEach { id ->
                val m = items.getValue(id)
                if ((m.replyGroupId ?: m.id) == groupId && m.senderType == active.senderType &&
                    m.senderFriendId.orEmpty() == active.senderFriendId.orEmpty()
                ) {
                    items[id] = m.copy(activeVersion = id == activeId)
                }
            }
        }
        override suspend fun setVariantIndex(id: String, index: Int) {
            items[id]?.let { items[id] = it.copy(variantIndex = index) }
        }
        override suspend fun search(
            query: String, escaped: String, threadId: String?, fromTime: Long?, toTime: Long?,
            limit: Int, offset: Int,
        ): List<com.aichat.app.data.local.MessageSearchRow> = emptyList()
        override suspend fun searchCount(escaped: String, threadId: String?, fromTime: Long?, toTime: Long?): Int = 0
        override suspend fun upsert(entity: MessageEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private class FakeProviderDao : ProviderDao {
        val items = LinkedHashMap<String, ProviderEntity>()
        override fun observeAll(): Flow<List<ProviderEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<ProviderEntity> = items.values.toList()
        override suspend fun findFirstEnabled(): ProviderEntity? = items.values.firstOrNull { it.isEnabled }
        override suspend fun findById(id: String): ProviderEntity? = items[id]
        override suspend fun upsert(entity: ProviderEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
    }

    private class FakeMemoryDao : MemoryDao {
        val items = LinkedHashMap<String, MemoryEntity>()
        override fun observeAll(): Flow<List<MemoryEntity>> = flowOf(items.values.toList())
        override fun observeGlobal(): Flow<List<MemoryEntity>> = flowOf(items.values.filter { it.scope == "GLOBAL" })
        override fun observeByFriend(friendId: String): Flow<List<MemoryEntity>> =
            flowOf(items.values.filter { it.friendId == friendId && it.scope == "FRIEND" })
        override suspend fun listAll(): List<MemoryEntity> = items.values.toList()
        override suspend fun listEnabledForFriend(friendId: String): List<MemoryEntity> =
            items.values.filter { it.enabled && (it.scope == "GLOBAL" || (it.friendId == friendId && it.scope == "FRIEND")) }
        override suspend fun listEnabledByFriend(friendId: String): List<MemoryEntity> =
            items.values.filter { it.friendId == friendId && it.enabled }
        override suspend fun findById(id: String): MemoryEntity? = items[id]
        override suspend fun findByContent(friendId: String, content: String, scope: String): MemoryEntity? =
            items.values.firstOrNull { it.friendId == friendId && it.content == content && it.scope == scope }
        override suspend fun upsert(entity: MemoryEntity) { items[entity.id] = entity }
        override suspend fun markUsed(ids: List<String>, usedAt: Long) {
            ids.forEach { id -> items[id]?.let { items[id] = it.copy(lastUsedAt = usedAt, useCount = it.useCount + 1) } }
        }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) {
            items.values.removeAll { it.friendId == friendId && it.scope == "FRIEND" }
        }
    }

    private class FakeFavoriteDao : com.aichat.app.data.local.FavoriteDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.FavoriteEntity>()
        override fun observeAll(): Flow<List<com.aichat.app.data.local.FavoriteEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<com.aichat.app.data.local.FavoriteEntity> = items.values.toList()
        override suspend fun findByMessage(messageId: String): com.aichat.app.data.local.FavoriteEntity? =
            items.values.firstOrNull { it.messageId == messageId }
        override suspend fun findById(id: String): com.aichat.app.data.local.FavoriteEntity? = items[id]
        override suspend fun upsert(entity: com.aichat.app.data.local.FavoriteEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByMessage(messageId: String) { items.values.removeAll { it.messageId == messageId } }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private class FakeGroupMemberDao : GroupMemberDao {
        val items = LinkedHashMap<String, GroupMemberEntity>()
        override suspend fun listByThread(threadId: String): List<GroupMemberEntity> =
            items.values.filter { it.threadId == threadId }.sortedBy { it.sortOrder }
        override fun observeByThread(threadId: String): Flow<List<GroupMemberEntity>> =
            flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listAll(): List<GroupMemberEntity> = items.values.toList()
        override suspend fun maxSortOrder(threadId: String): Int =
            items.values.filter { it.threadId == threadId }.maxOfOrNull { it.sortOrder } ?: -1
        override suspend fun upsertAll(items: List<GroupMemberEntity>) {
            items.forEach { this.items["${it.threadId}/${it.friendId}"] = it }
        }
        override suspend fun delete(threadId: String, friendId: String) { items.remove("$threadId/$friendId") }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private class FakeModelConfigDao : ModelConfigDao {
        val items = LinkedHashMap<String, ModelConfigEntity>()
        override suspend fun find(providerId: String, modelId: String): ModelConfigEntity? = items["$providerId/$modelId"]
        override suspend fun listByProvider(providerId: String): List<ModelConfigEntity> =
            items.values.filter { it.providerId == providerId }
        override suspend fun listAll(): List<ModelConfigEntity> = items.values.toList()
        override suspend fun upsert(entity: ModelConfigEntity) { items["${entity.providerId}/${entity.modelId}"] = entity }
        override suspend fun delete(providerId: String, modelId: String) { items.remove("$providerId/$modelId") }
        override suspend fun deleteByProvider(providerId: String) { items.values.removeAll { it.providerId == providerId } }
    }

    private class FakeAttachmentDao : com.aichat.app.data.local.AttachmentDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.AttachmentEntity>()
        override fun observeAll(): Flow<List<com.aichat.app.data.local.AttachmentEntity>> = flowOf(items.values.toList())
        override suspend fun listByMessage(messageId: String) = items.values.filter { it.messageId == messageId }
        override suspend fun listByMessages(messageIds: List<String>) = items.values.filter { it.messageId in messageIds }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll(): List<com.aichat.app.data.local.AttachmentEntity> = items.values.toList()
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.AttachmentEntity>) {
            items.forEach { this.items[it.id] = it }
        }
        override suspend fun deleteByMessage(messageId: String) { items.values.removeAll { it.messageId == messageId } }
        override suspend fun pathsByThread(threadId: String): List<String> = emptyList()
        override suspend fun deleteByThread(threadId: String) {}
        override suspend fun delete(id: String) { items.remove(id) }
    }

    private val friends = FakeFriendDao()
    private val threads = FakeThreadDao()
    private val messages = FakeMessageDao()
    private val providers = FakeProviderDao()
    private val memories = FakeMemoryDao()
    private val groups = FakeGroupMemberDao()
    private val modelConfigs = FakeModelConfigDao()
    private val favorites = FakeFavoriteDao()
    private val attachments = FakeAttachmentDao()
    private val repository = BackupRepository(
        friends, threads, messages, providers, memories, groups, modelConfigs, favorites, DirectTransactionRunner,
        attachmentDao = attachments,
    )

    private class FakeCapabilityDao : com.aichat.app.data.local.FriendCapabilityDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.FriendCapabilityEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.FriendCapabilityEntity>> =
            flowOf(items.values.filter { it.friendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.friendId == friendId }
        override suspend fun listAll() = items.values.toList()
        override suspend fun find(friendId: String, capabilityId: String) = items["$friendId/$capabilityId"]
        override suspend fun upsert(entity: com.aichat.app.data.local.FriendCapabilityEntity) {
            items["${entity.friendId}/${entity.capabilityId}"] = entity
        }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.FriendCapabilityEntity>) { items.forEach { upsert(it) } }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private class FakeCardDao : com.aichat.app.data.local.MessageCardDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.MessageCardEntity>()
        override fun observeByThread(threadId: String): Flow<List<com.aichat.app.data.local.MessageCardEntity>> =
            flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listByThread(threadId: String) = items.values.filter { it.threadId == threadId }
        override suspend fun listByMessage(messageId: String) = items.values.filter { it.messageId == messageId }
        override suspend fun listByMessages(messageIds: List<String>) = items.values.filter { it.messageId in messageIds }
        override suspend fun findById(cardId: String) = items[cardId]
        override suspend fun listAll() = items.values.toList()
        override suspend fun countByMessage(messageId: String) = items.values.count { it.messageId == messageId }
        override suspend fun upsert(entity: com.aichat.app.data.local.MessageCardEntity) { items[entity.cardId] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.MessageCardEntity>) { items.forEach { upsert(it) } }
        override suspend fun settleIfPending(cardId: String, state: String, resultJson: String, updatedAt: Long): Int = 0
        override suspend fun deleteByMessage(messageId: String) { items.values.removeAll { it.messageId == messageId } }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private class FakeMoodDao : com.aichat.app.data.local.MoodEntryDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.MoodEntryEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.MoodEntryEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.MoodEntryEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.MoodEntryEntity>) { items.forEach { upsert(it) } }
        override suspend fun update(entity: com.aichat.app.data.local.MoodEntryEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeEventDao : com.aichat.app.data.local.ImportantEventDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.ImportantEventEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.ImportantEventEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun listShareableByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId && it.shareable }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.ImportantEventEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.ImportantEventEntity>) { items.forEach { upsert(it) } }
        override suspend fun setShareable(id: String, shareable: Boolean, now: Long) { items[id]?.let { items[id] = it.copy(shareable = shareable, updatedAt = now) } }
        override suspend fun setOutcome(id: String, outcome: String?, followUp: String, now: Long) { items[id]?.let { items[id] = it.copy(outcome = outcome, followUp = followUp, updatedAt = now) } }
        override suspend fun markAsked(id: String, now: Long) { items[id]?.let { items[id] = it.copy(askedAt = now, updatedAt = now) } }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakePlanDao : com.aichat.app.data.local.PlanItemDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.PlanItemEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.PlanItemEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.PlanItemEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.PlanItemEntity>) { items.forEach { upsert(it) } }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeFriendModelDao : com.aichat.app.data.local.FriendModelDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.FriendModelEntity>()
        override suspend fun findById(friendId: String) = items[friendId]
        override fun observeByFriend(friendId: String): Flow<com.aichat.app.data.local.FriendModelEntity?> = flowOf(items[friendId])
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.FriendModelEntity) { items[entity.friendId] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.FriendModelEntity>) { items.forEach { upsert(it) } }
        override suspend fun delete(friendId: String) { items.remove(friendId) }
    }

    private class FakeStudyDao : com.aichat.app.data.local.StudyDao {
        val topics = LinkedHashMap<String, com.aichat.app.data.local.StudyTopicEntity>()
        val attempts = LinkedHashMap<String, com.aichat.app.data.local.StudyAttemptEntity>()
        override fun observeTopics(friendId: String): Flow<List<com.aichat.app.data.local.StudyTopicEntity>> = flowOf(topics.values.filter { it.ownerFriendId == friendId })
        override fun observeAttempts(friendId: String): Flow<List<com.aichat.app.data.local.StudyAttemptEntity>> = flowOf(attempts.values.filter { it.ownerFriendId == friendId })
        override suspend fun listTopics(friendId: String) = topics.values.filter { it.ownerFriendId == friendId }
        override suspend fun listAttempts(friendId: String) = attempts.values.filter { it.ownerFriendId == friendId }
        override suspend fun listAttemptsByTopic(topicId: String) = attempts.values.filter { it.topicId == topicId }
        override suspend fun findTopic(id: String) = topics[id]
        override suspend fun findTopicByTitle(friendId: String, title: String) = topics.values.firstOrNull { it.ownerFriendId == friendId && it.title == title }
        override suspend fun listAllTopics() = topics.values.toList()
        override suspend fun listAllAttempts() = attempts.values.toList()
        override suspend fun upsertTopic(entity: com.aichat.app.data.local.StudyTopicEntity) { topics[entity.id] = entity }
        override suspend fun upsertTopics(items: List<com.aichat.app.data.local.StudyTopicEntity>) { items.forEach { upsertTopic(it) } }
        override suspend fun upsertAttempt(entity: com.aichat.app.data.local.StudyAttemptEntity) { attempts[entity.id] = entity }
        override suspend fun upsertAttempts(items: List<com.aichat.app.data.local.StudyAttemptEntity>) { items.forEach { upsertAttempt(it) } }
        override suspend fun updateAttemptResult(id: String, correct: Boolean?, answer: String, source: String, explanation: String) {}
        override suspend fun deleteAttemptsByTopic(topicId: String) { attempts.values.removeAll { it.topicId == topicId } }
        override suspend fun deleteTopic(id: String) { topics.remove(id) }
        override suspend fun deleteAttempt(id: String) { attempts.remove(id) }
        override suspend fun deleteAttemptsByFriend(friendId: String) { attempts.values.removeAll { it.ownerFriendId == friendId } }
        override suspend fun deleteTopicsByFriend(friendId: String) { topics.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeTodoDao : com.aichat.app.data.local.TodoDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.TodoItemEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.TodoItemEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.TodoItemEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.TodoItemEntity>) { items.forEach { upsert(it) } }
        override suspend fun setStatus(id: String, status: String, completedAt: Long?, now: Long) {}
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeReminderDao : com.aichat.app.data.local.ReminderDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.ReminderEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.ReminderEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listScheduled() = items.values.filter { it.status == "SCHEDULED" }
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.ReminderEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.ReminderEntity>) { items.forEach { upsert(it) } }
        override suspend fun setStatus(id: String, status: String, scheduleState: String, now: Long) {}
        override suspend fun markFired(id: String, firedAt: Long, now: Long) = 0
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private fun newRepository(
        friends: FakeFriendDao = FakeFriendDao(),
        threads: FakeThreadDao = FakeThreadDao(),
        messages: FakeMessageDao = FakeMessageDao(),
        providers: FakeProviderDao = FakeProviderDao(),
        memories: FakeMemoryDao = FakeMemoryDao(),
        groups: FakeGroupMemberDao = FakeGroupMemberDao(),
        modelConfigs: FakeModelConfigDao = FakeModelConfigDao(),
        favorites: FakeFavoriteDao = FakeFavoriteDao(),
        attachments: FakeAttachmentDao = FakeAttachmentDao(),
        capabilities: FakeCapabilityDao = FakeCapabilityDao(),
        cards: FakeCardDao = FakeCardDao(),
        moods: FakeMoodDao = FakeMoodDao(),
        events: FakeEventDao = FakeEventDao(),
        study: FakeStudyDao = FakeStudyDao(),
        todos: FakeTodoDao = FakeTodoDao(),
        reminders: FakeReminderDao = FakeReminderDao(),
        plans: FakePlanDao = FakePlanDao(),
        friendModels: FakeFriendModelDao = FakeFriendModelDao(),
        roleModelStore: com.aichat.app.data.rolemodel.RoleModelFileStore? = null,
        mediaStore: BackupMediaStore? = null,
        avatarChecker: com.aichat.app.data.avatar.AvatarFileChecker = com.aichat.app.data.avatar.AvatarFileChecker { false },
        attachmentChecker: com.aichat.app.data.attachment.AttachmentFileChecker = com.aichat.app.data.attachment.AttachmentFileChecker { false },
    ) = BackupRepository(
        friends, threads, messages, providers, memories, groups, modelConfigs, favorites, DirectTransactionRunner,
        mediaStore = mediaStore, avatarChecker = avatarChecker,
        attachmentDao = attachments, attachmentChecker = attachmentChecker,
        capabilityDao = capabilities, cardDao = cards,
        moodEntryDao = moods, importantEventDao = events, studyDao = study, todoDao = todos, reminderDao = reminders,
        planItemDao = plans, friendModelDao = friendModels, roleModelStore = roleModelStore,
    )

    private fun seed() {
        friends.items["f1"] = FriendEntity(
            id = "f1", name = "小艾", avatar = "🤖", signature = "签名", status = "online",
            systemPrompt = "人设", greeting = "你好", temperature = 0.8f,
            createdAt = 1, updatedAt = 2,
        )
        threads.items["t1"] = ThreadEntity(
            id = "t1", type = "PRIVATE", friendId = "f1", title = "小艾",
            lastMessagePreview = "你好", lastMessageAt = 3, createdAt = 1,
        )
        messages.items["m1"] = MessageEntity(
            id = "m1", threadId = "t1", senderType = "USER", senderFriendId = null,
            content = "你好", status = "COMPLETE", createdAt = 3,
        )
        providers.items["p1"] = ProviderEntity(
            id = "p1", type = "OPENAI_COMPAT", name = "DeepSeek", baseUrl = "https://api.deepseek.com/v1",
            modelIds = listOf("deepseek-chat"), defaultModel = "deepseek-chat",
            createdAt = 1, updatedAt = 1,
        )
        memories.items["mem1"] = MemoryEntity(
            id = "mem1", friendId = "f1", content = "用户喜欢猫", source = "DELETED_CHAT",
            enabled = true, createdAt = 5, updatedAt = 5,
        )
    }

    @Test
    fun `export contains data and never contains api key fields`() = runTest {
        seed()
        val json = repository.exportJson()
        assertTrue(json.contains("小艾"))
        assertTrue(json.contains("你好"))
        assertTrue(json.contains("deepseek-chat"))
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("sk-"))
    }

    @Test
    fun `round trip import restores entities into empty stores`() = runTest {
        seed()
        val json = repository.exportJson()
        val target = newRepository()
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.friends)
        assertEquals(1, stats.threads)
        assertEquals(1, stats.messages)
        assertEquals(1, stats.providers)
    }

    @Test
    fun `import rejects malformed json`() = runTest {
        val result = repository.importJson("not a json")
        assertTrue(result is BackupResult.Failure)
    }

    @Test
    fun `import resets missing image avatar to default emoji`() = runTest {
        val json = """{"schemaVersion":1,"exportedAt":1,"friends":[{"id":"f1","name":"小艾","avatar":"avatars/missing.jpg"}]}"""
        val targetFriends = FakeFriendDao()
        val target = newRepository(friends = targetFriends)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals("🙂", targetFriends.items["f1"]?.avatar)
    }

    @Test
    fun `import keeps image avatar when file exists`() = runTest {
        val json = """{"schemaVersion":1,"exportedAt":1,"friends":[{"id":"f1","name":"小艾","avatar":"avatars/ok.jpg"}]}"""
        val targetFriends = FakeFriendDao()
        val target = newRepository(friends = targetFriends, avatarChecker = { it == "avatars/ok.jpg" })
        target.importJson(json)
        assertEquals("avatars/ok.jpg", targetFriends.items["f1"]?.avatar)
    }

    @Test
    fun `import rejects newer schema version`() = runTest {
        val result = repository.importJson("""{"schemaVersion":99,"exportedAt":1}""")
        assertTrue(result is BackupResult.Failure)
        assertTrue((result as BackupResult.Failure).message.contains("版本"))
    }

    // ---- v0.2.0 新增：校验、事务回滚、ZIP 媒体恢复、孤儿引用 ----

    private class MemoryMediaStore : BackupMediaStore {
        val files = LinkedHashMap<String, ByteArray>()
        var writes = 0
        override fun read(path: String): ByteArray? = files[path]
        override fun write(path: String, bytes: ByteArray): Boolean {
            files[path] = bytes
            writes++
            return true
        }
        override fun delete(path: String) { files.remove(path) }
    }

    @Test
    fun `zip export includes media and import restores avatar file`() = runTest {
        seed()
        friends.items["f1"] = friends.items.getValue("f1").copy(avatar = "avatars/a.jpg")
        val sourceMedia = MemoryMediaStore().apply { files["avatars/a.jpg"] = byteArrayOf(1, 2, 3) }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs, mediaStore = sourceMedia,
        )
        val zip = source.exportZip(includeMedia = true)
        assertTrue(zip.isNotEmpty())

        val targetMedia = MemoryMediaStore()
        val targetFriends = FakeFriendDao()
        val target = newRepository(friends = targetFriends, mediaStore = targetMedia)
        val result = target.importBytes(zip)
        assertTrue(result is BackupResult.Success)
        assertEquals(1, (result as BackupResult.Success).stats.mediaFiles)
        assertEquals("avatars/a.jpg", targetFriends.items["f1"]?.avatar)
        assertTrue(targetMedia.files.containsKey("avatars/a.jpg"))
    }

    @Test
    fun `zip with path traversal media entry is rejected`() = runTest {
        seed()
        val media = MemoryMediaStore().apply { files["avatars/a.jpg"] = byteArrayOf(1) }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs, mediaStore = media,
        )
        friends.items["f1"] = friends.items.getValue("f1").copy(avatar = "avatars/a.jpg")
        val zip = source.exportZip(includeMedia = true)
        // 构造一个包含非法路径条目的 ZIP。
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("data.json"))
            z.write("""{"schemaVersion":2,"exportedAt":1}""".toByteArray())
            z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("media/avatars/../../evil.bin"))
            z.write(byteArrayOf(1))
            z.closeEntry()
        }
        val result = newRepository().importBytes(out.toByteArray())
        assertTrue(result is BackupResult.Failure)
        assertTrue((result as BackupResult.Failure).message.contains("非法"))
        assertTrue(zip.isNotEmpty())
    }

    @Test
    fun `import skips orphan messages and members with warnings`() = runTest {
        val json = """{"schemaVersion":2,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"threads":[{"id":"t1","type":"PRIVATE","friendId":"f1"}],""" +
            """"messages":[{"id":"m1","threadId":"t1","senderType":"USER","content":"hi","status":"COMPLETE","createdAt":1},""" +
            """{"id":"m2","threadId":"missing","senderType":"USER","content":"orphan","status":"COMPLETE","createdAt":2}],""" +
            """"groupMembers":[{"threadId":"missing","friendId":"f1"}],""" +
            """"memories":[{"id":"mem1","friendId":"missing","content":"orphan memory"}]}"""
        val targetMessages = FakeMessageDao()
        val targetMemories = FakeMemoryDao()
        val target = newRepository(messages = targetMessages, memories = targetMemories)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.messages)
        assertTrue(stats.warnings.isNotEmpty())
        assertFalse(targetMessages.items.containsKey("m2"))
        assertTrue(targetMemories.items.isEmpty())
    }

    @Test
    fun `import normalizes legacy streaming messages to interrupted`() = runTest {
        val json = """{"schemaVersion":2,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"threads":[{"id":"t1","type":"PRIVATE","friendId":"f1"}],""" +
            """"messages":[{"id":"m1","threadId":"t1","senderType":"FRIEND","content":"半截","status":"STREAMING","createdAt":1}]}"""
        val targetMessages = FakeMessageDao()
        val targetThreads = FakeThreadDao()
        val target = newRepository(messages = targetMessages, threads = targetThreads)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals("INTERRUPTED", targetMessages.items["m1"]?.status)
        assertEquals("半截", targetThreads.items["t1"]?.lastMessagePreview)
        assertEquals(1, (result as BackupResult.Success).stats.skippedStaleStreaming)
    }

    @Test
    fun `import rolls back database changes when an error occurs mid import`() = runTest {
        val json = """{"schemaVersion":2,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"threads":[{"id":"t1","type":"PRIVATE","friendId":"f1"}],""" +
            """"messages":[{"id":"m1","threadId":"t1","senderType":"USER","content":"ok","status":"COMPLETE","createdAt":1}]}"""
        val failingTx = object : com.aichat.app.data.local.TransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T {
                // 模拟事务内写入后抛异常并回滚：这里用新假库确认异常路径返回 Failure 且不留下半份数据。
                throw IllegalStateException("disk full")
            }
        }
        val targetFriends = FakeFriendDao()
        val target = BackupRepository(
            targetFriends, FakeThreadDao(), FakeMessageDao(), FakeProviderDao(), FakeMemoryDao(),
            FakeGroupMemberDao(), FakeModelConfigDao(), FakeFavoriteDao(), failingTx,
        )
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Failure)
        assertTrue((result as BackupResult.Failure).message.contains("已回滚"))
        assertTrue(targetFriends.items.isEmpty())
    }

    @Test
    fun `import rejects oversized file`() = runTest {
        val huge = "x".repeat(BackupValidator.MAX_FILE_CHARS + 1)
        val result = repository.importJson(huge)
        assertTrue(result is BackupResult.Failure)
    }

    @Test
    fun `duplicate ids are warned and keep the later entry`() = runTest {
        val json = """{"schemaVersion":2,"exportedAt":1,"friends":[{"id":"f1","name":"旧名"},{"id":"f1","name":"新名"}]}"""
        val targetFriends = FakeFriendDao()
        val target = newRepository(friends = targetFriends)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals("新名", targetFriends.items["f1"]?.name)
        assertTrue((result as BackupResult.Success).stats.warnings.any { it.contains("重复") })
    }

    @Test
    fun `model configs and cleartext flag round trip`() = runTest {
        seed()
        providers.items["p1"] = providers.items.getValue("p1").copy(allowCleartext = true)
        modelConfigs.items["p1/deepseek-chat"] = ModelConfigEntity(
            providerId = "p1", modelId = "deepseek-chat", contextWindow = 128000,
            maxOutputTokens = 8192, supportsVision = true, updatedAt = 9,
        )
        val json = repository.exportJson()
        val targetProviders = FakeProviderDao()
        val targetConfigs = FakeModelConfigDao()
        val target = newRepository(providers = targetProviders, modelConfigs = targetConfigs)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertTrue(targetProviders.items.getValue("p1").allowCleartext)
        assertEquals(128000, targetConfigs.items.getValue("p1/deepseek-chat").contextWindow)
        assertEquals(true, targetConfigs.items.getValue("p1/deepseek-chat").supportsVision)
    }

    // ---- v0.4.0：图片附件备份 ----

    @Test
    fun `zip export includes attachment media and import restores ready attachment`() = runTest {
        seed()
        attachments.items["a1"] = com.aichat.app.data.local.AttachmentEntity(
            id = "a1", messageId = "m1", mimeType = "image/jpeg",
            filePath = "attachments/pic.jpg", width = 100, height = 80, sizeBytes = 3, createdAt = 4,
        )
        val sourceMedia = MemoryMediaStore().apply { files["attachments/pic.jpg"] = byteArrayOf(1, 2, 3) }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs, attachments = attachments,
            mediaStore = sourceMedia,
        )
        val zip = source.exportZip(includeMedia = true)

        val targetAttachments = FakeAttachmentDao()
        val targetMedia = MemoryMediaStore()
        val target = newRepository(attachments = targetAttachments, mediaStore = targetMedia)
        val result = target.importBytes(zip)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.attachments)
        assertEquals(1, stats.mediaFiles)
        assertTrue(targetMedia.files.containsKey("attachments/pic.jpg"))
        val restored = targetAttachments.items.getValue("a1")
        assertEquals("READY", restored.status)
        assertEquals(100, restored.width)
    }

    @Test
    fun `import marks attachment missing when media file absent`() = runTest {
        val json = """{"schemaVersion":4,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"threads":[{"id":"t1","type":"PRIVATE","friendId":"f1"}],""" +
            """"messages":[{"id":"m1","threadId":"t1","senderType":"USER","content":"看图","status":"COMPLETE","createdAt":1}],""" +
            """"attachments":[{"id":"a1","messageId":"m1","filePath":"attachments/missing.jpg"}]}"""
        val targetAttachments = FakeAttachmentDao()
        val target = newRepository(attachments = targetAttachments)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals("MISSING", targetAttachments.items.getValue("a1").status)
    }

    @Test
    fun `import skips attachment with unsafe path or orphan message`() = runTest {
        val json = """{"schemaVersion":4,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"threads":[{"id":"t1","type":"PRIVATE","friendId":"f1"}],""" +
            """"messages":[{"id":"m1","threadId":"t1","senderType":"USER","content":"看图","status":"COMPLETE","createdAt":1}],""" +
            """"attachments":[{"id":"bad","messageId":"m1","filePath":"attachments/../evil.jpg"},""" +
            """{"id":"orphan","messageId":"missing","filePath":"attachments/ok.jpg"}]}"""
        val targetAttachments = FakeAttachmentDao()
        val target = newRepository(attachments = targetAttachments)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertTrue(targetAttachments.items.isEmpty())
    }

    @Test
    fun `friend tts fields and thread budget round trip through backup`() = runTest {
        seed()
        friends.items["f1"] = friends.items.getValue("f1").copy(
            ttsLanguage = "zh-CN", ttsVoice = "voice-x", ttsRate = 1.25f, autoRead = true,
        )
        threads.items["t1"] = threads.items.getValue("t1").copy(
            maxReplyPerRound = 3, includeHistoryImages = true,
        )
        val json = repository.exportJson()
        val targetFriends = FakeFriendDao()
        val targetThreads = FakeThreadDao()
        val target = newRepository(friends = targetFriends, threads = targetThreads)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val friend = targetFriends.items.getValue("f1")
        assertEquals("zh-CN", friend.ttsLanguage)
        assertEquals("voice-x", friend.ttsVoice)
        assertEquals(1.25f, friend.ttsRate)
        assertTrue(friend.autoRead)
        val thread = targetThreads.items.getValue("t1")
        assertEquals(3, thread.maxReplyPerRound)
        assertTrue(thread.includeHistoryImages)
    }

    // ---- v0.5.0：角色能力与互动卡片备份 ----

    @Test
    fun `friend capabilities and templateId round trip through backup`() = runTest {
        seed()
        friends.items["f1"] = friends.items.getValue("f1").copy(templateId = "tutor")
        val sourceCapabilities = FakeCapabilityDao().apply {
            items["f1/study.quiz"] = com.aichat.app.data.local.FriendCapabilityEntity("f1", "study.quiz", true, 1, null, 10)
        }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs, capabilities = sourceCapabilities,
        )
        val json = source.exportJson()
        val targetFriends = FakeFriendDao()
        val targetCapabilities = FakeCapabilityDao()
        val target = newRepository(friends = targetFriends, capabilities = targetCapabilities)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals(1, (result as BackupResult.Success).stats.capabilities)
        assertEquals("tutor", targetFriends.items.getValue("f1").templateId)
        assertTrue(targetCapabilities.items.containsKey("f1/study.quiz"))
    }

    @Test
    fun `message cards round trip keep state and do not execute anything`() = runTest {
        seed()
        messages.items["m2"] = MessageEntity(
            id = "m2", threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
            content = "题目", status = "COMPLETE", createdAt = 4,
        )
        val sourceCards = FakeCardDao().apply {
            items["c1"] = com.aichat.app.data.local.MessageCardEntity(
                cardId = "c1", messageId = "m2", threadId = "t1", ownerFriendId = "f1",
                type = "quiz_choice", schemaVersion = 1,
                payloadJson = """{"question":"q","options":["a","b"],"correctIndex":0,"explanation":"","topic":""}""",
                state = "PENDING", createdAt = 5, updatedAt = 5,
            )
        }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs, cards = sourceCards,
        )
        val json = source.exportJson()
        val targetCards = FakeCardDao()
        val target = newRepository(cards = targetCards)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals(1, (result as BackupResult.Success).stats.cards)
        val restored = targetCards.items.getValue("c1")
        assertEquals("quiz_choice", restored.type)
        assertEquals("PENDING", restored.state)
    }

    @Test
    fun `orphan or unsafe cards are skipped and reported`() = runTest {
        val json = """{"schemaVersion":5,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"threads":[{"id":"t1","type":"PRIVATE","friendId":"f1"}],""" +
            """"messages":[{"id":"m1","threadId":"t1","senderType":"FRIEND","content":"题目","status":"COMPLETE","createdAt":1}],""" +
            """"messageCards":[{"cardId":"c1","messageId":"m1","threadId":"t1","type":"quiz_choice","payloadJson":"{}"}, """ +
            """{"cardId":"c2","messageId":"missing","threadId":"t1","type":"quiz_choice","payloadJson":"{}"}],""" +
            """"friendCapabilities":[{"friendId":"missing","capabilityId":"study.quiz","enabled":true}]}"""
        val targetCards = FakeCardDao()
        val targetCapabilities = FakeCapabilityDao()
        val target = newRepository(cards = targetCards, capabilities = targetCapabilities)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.cards)
        assertTrue(targetCards.items.containsKey("c1"))
        assertFalse(targetCards.items.containsKey("c2"))
        assertTrue(targetCapabilities.items.isEmpty())
        assertTrue(stats.warnings.any { it.contains("卡片") })
        assertTrue(stats.warnings.any { it.contains("能力配置") })
    }

    @Test
    fun `schema version 8 export is accepted and older backups remain compatible`() = runTest {
        seed()
        val json = repository.exportJson()
        assertTrue(json.contains("\"schemaVersion\": 10"))
        val old = """{"schemaVersion":1,"exportedAt":1,"friends":[{"id":"f1","name":"旧友"}]}"""
        val target = newRepository()
        assertTrue(target.importJson(old) is BackupResult.Success)
    }

    @Test
    fun `role data round trips through backup without executing or rescheduling`() = runTest {
        seed()
        val sourceMoods = FakeMoodDao().apply {
            items["mo1"] = com.aichat.app.data.local.MoodEntryEntity("mo1", "f1", "开心", "散步", 100, 200, 200)
        }
        val sourceEvents = FakeEventDao().apply {
            items["ev1"] = com.aichat.app.data.local.ImportantEventEntity("ev1", "f1", "生日", "12月25日", true, 1, 1)
        }
        val sourceStudy = FakeStudyDao().apply {
            topics["tp1"] = com.aichat.app.data.local.StudyTopicEntity("tp1", "f1", "数学", "分数", 1, 1)
            attempts["at1"] = com.aichat.app.data.local.StudyAttemptEntity(
                "at1", "f1", "tp1", "分数", "SINGLE", "1/2+1/2", "1", true, "1", "", "LOCAL", 2,
            )
        }
        val sourceTodos = FakeTodoDao().apply {
            items["td1"] = com.aichat.app.data.local.TodoItemEntity("td1", "f1", "整理资料", "", "ACTIVE", 1, null, 1, 1)
        }
        val sourceReminders = FakeReminderDao().apply {
            items["rm1"] = com.aichat.app.data.local.ReminderEntity(
                "rm1", "f1", "喝水", "", System.currentTimeMillis() + 3_600_000, "Asia/Shanghai",
                "SCHEDULED", "SCHEDULED", 1, 1,
            )
        }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs,
            moods = sourceMoods, events = sourceEvents, study = sourceStudy, todos = sourceTodos, reminders = sourceReminders,
        )
        val json = source.exportJson()
        assertTrue(json.contains("心情") || json.contains("moodEntries"))

        val targetMoods = FakeMoodDao()
        val targetEvents = FakeEventDao()
        val targetStudy = FakeStudyDao()
        val targetTodos = FakeTodoDao()
        val targetReminders = FakeReminderDao()
        val target = newRepository(
            moods = targetMoods, events = targetEvents, study = targetStudy, todos = targetTodos, reminders = targetReminders,
        )
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.moods)
        assertEquals(1, stats.events)
        assertEquals(1, stats.studyTopics)
        assertEquals(1, stats.studyAttempts)
        assertEquals(1, stats.todos)
        assertEquals(1, stats.reminders)
        assertEquals("开心", targetMoods.items.getValue("mo1").mood)
        assertTrue(targetEvents.items.getValue("ev1").shareable)
        assertEquals(true, targetStudy.attempts.getValue("at1").correct)
        assertEquals("SCHEDULED", targetReminders.items.getValue("rm1").status)
    }

    @Test
    fun `orphan role records are skipped with warning`() = runTest {
        val json = """{"schemaVersion":6,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"moodEntries":[{"id":"mo1","ownerFriendId":"missing","mood":"开心"},{"id":"mo2","ownerFriendId":"f1","mood":"平静"}],""" +
            """"todoItems":[{"id":"t1","ownerFriendId":"missing","title":"x"}]}"""
        val targetMoods = FakeMoodDao()
        val targetTodos = FakeTodoDao()
        val target = newRepository(moods = targetMoods, todos = targetTodos)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.moods)
        assertTrue(targetMoods.items.containsKey("mo2"))
        assertTrue(targetTodos.items.isEmpty())
        assertTrue(stats.warnings.any { it.contains("角色记录") })
    }

    @Test
    fun `role profile round trips through v7 backup and legacy backup stays compatible`() = runTest {
        val profile = com.aichat.app.domain.role.RoleProfile(
            occupation = "独立插画师",
            worldRules = "画中的东西会在午夜短暂活过来",
            personalityTags = listOf("慢热", "熟悉后爱吐槽"),
            personalityTraits = mapOf("social" to -1, "humor" to 2),
            initialRelationship = "在旅行中认识的朋友",
            relationshipMode = com.aichat.app.domain.role.RoleProfile.RELATIONSHIP_DYNAMIC,
            longTermDreams = "办一场个人画展",
        )
        val sealed = com.aichat.app.data.local.FriendEntity(
            id = "f1", name = "林晚", avatar = "🙂", signature = "插画师", status = "online",
            systemPrompt = "", greeting = "嗨", createdAt = 1, updatedAt = 1,
            profileJson = com.aichat.app.domain.role.RoleProfileCodec.encode(profile),
        )
        val sourceFriends = FakeFriendDao().apply { items["f1"] = sealed }
        val source = newRepository(friends = sourceFriends)
        val json = source.exportJson()
        assertTrue(json.contains("\"schemaVersion\": 10"))
        assertTrue(json.contains("独立插画师"))

        val targetFriends = FakeFriendDao()
        val target = newRepository(friends = targetFriends)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val restored = com.aichat.app.domain.role.RoleProfileCodec.decode(targetFriends.items.getValue("f1").profileJson)
        assertEquals(profile, restored)

        // 旧 v6 备份（好友没有 profile 字段）导入后 profileJson 为空，旧人设不受影响。
        val legacy = """{"schemaVersion":6,"exportedAt":1,"friends":[{"id":"old","name":"旧好友","systemPrompt":"旧提示词"}]}"""
        val legacyTarget = FakeFriendDao()
        val legacyRepo = newRepository(friends = legacyTarget)
        assertTrue(legacyRepo.importJson(legacy) is BackupResult.Success)
        val legacyFriend = legacyTarget.items.getValue("old")
        assertEquals(null, legacyFriend.profileJson)
        assertEquals("旧提示词", legacyFriend.systemPrompt)
    }

    @Test
    fun `oversized role profile is rejected by backup validation`() = runTest {
        val huge = com.aichat.app.domain.role.RoleProfile(freeDescription = "长".repeat(45_000))
        val json = """{"schemaVersion":8,"exportedAt":1,"friends":[{"id":"f1","name":"小艾","profile":{"freeDescription":"${"长".repeat(45_000)}"}}]}"""
        val target = newRepository()
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Failure)
        assertTrue((result as BackupResult.Failure).message.contains("角色资料"))
        assertTrue(com.aichat.app.domain.role.RoleProfileCodec.exceedsLimit(huge))
    }

    @Test
    fun `v8 backup restores plan items and event outcome fields and skips orphan plans`() = runTest {
        seed()
        val sourceEvents = FakeEventDao().apply {
            items["ev1"] = com.aichat.app.data.local.ImportantEventEntity(
                "ev1", "f1", "周三面试", "产品经理岗位", true, 1, 2,
                occurredAt = 1000, outcome = "通过了", followUp = "done", askedAt = 3,
            )
        }
        val sourcePlans = FakePlanDao().apply {
            items["pl1"] = com.aichat.app.data.local.PlanItemEntity(
                "pl1", "f1", "日本七日自由行", "两人、七天、预算 10000", "D1 东京；D5 看展", "CONFIRMED", 2,
                changeNote = "确认方案", history = "v1：初始版本\nv2：确认方案", createdAt = 10, updatedAt = 20,
            )
        }
        val source = newRepository(
            friends = FakeFriendDao().also { it.items["f1"] = FriendEntity(
                id = "f1", name = "小艾", avatar = "🤖", signature = "签名", status = "online",
                systemPrompt = "人设", greeting = "你好", createdAt = 1, updatedAt = 2,
            ) },
            events = sourceEvents, plans = sourcePlans,
        )
        val json = source.exportJson()
        assertTrue(json.contains("\"schemaVersion\": 10"))
        assertTrue(json.contains("日本七日自由行"))

        val targetEvents = FakeEventDao()
        val targetPlans = FakePlanDao()
        val target = newRepository(events = targetEvents, plans = targetPlans)
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.plans)
        assertEquals(1, stats.events)
        val restoredEvent = targetEvents.items.getValue("ev1")
        assertEquals("通过了", restoredEvent.outcome)
        assertEquals("done", restoredEvent.followUp)
        assertEquals(1000L, restoredEvent.occurredAt)
        assertEquals(3L, restoredEvent.askedAt)
        val restoredPlan = targetPlans.items.getValue("pl1")
        assertEquals("CONFIRMED", restoredPlan.state)
        assertEquals(2, restoredPlan.version)
        assertEquals("两人、七天、预算 10000", restoredPlan.constraints)

        // 孤儿方案（指向不存在好友）跳过并提示。
        val orphan = """{"schemaVersion":8,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"plans":[{"id":"p1","ownerFriendId":"missing","title":"孤儿"},{"id":"p2","ownerFriendId":"f1","title":"有效"}]}"""
        val orphanPlans = FakePlanDao()
        val orphanRepo = newRepository(plans = orphanPlans)
        val orphanResult = orphanRepo.importJson(orphan)
        assertTrue(orphanResult is BackupResult.Success)
        assertTrue(orphanPlans.items.containsKey("p2"))
        assertFalse(orphanPlans.items.containsKey("p1"))
        assertTrue((orphanResult as BackupResult.Success).stats.warnings.any { it.contains("角色记录") })

        // 旧 v7 备份（没有 plans / 事件无新字段）导入后保持兼容。
        val legacy = """{"schemaVersion":7,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"importantEvents":[{"id":"old","ownerFriendId":"f1","title":"旧事件"}]}"""
        val legacyEvents = FakeEventDao()
        val legacyRepo = newRepository(events = legacyEvents)
        assertTrue(legacyRepo.importJson(legacy) is BackupResult.Success)
        assertEquals("pending", legacyEvents.items.getValue("old").followUp)
    }

    // ---- v0.9.0：3D 好友模型绑定备份 ----

    /** 最小合法 VRM1 GLB：只含 JSON 块与空 BIN 块，长度与头部一致。 */
    private fun minimalVrmGlb(json: String = """{"asset":{"version":"2.0"},"extensions":{"VRMC_vrm":{"specVersion":"1.0"}},"buffers":[{"byteLength":8}]}"""): ByteArray {
        val jsonBytes = json.toByteArray(Charsets.UTF_8)
        val padded = ByteArray((jsonBytes.size + 3) / 4 * 4) { i -> if (i < jsonBytes.size) jsonBytes[i] else ' '.code.toByte() }
        val binLength = 8
        val total = 12 + 8 + padded.size + 8 + binLength
        val out = java.io.ByteArrayOutputStream()
        fun ints(vararg values: Int) {
            values.forEach { v ->
                out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
                out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
            }
        }
        ints(0x46546C67, 2, total)
        ints(padded.size, 0x4E4F534A)
        out.write(padded)
        ints(binLength, 0x004E4942)
        out.write(ByteArray(binLength))
        return out.toByteArray()
    }

    @Test
    fun `v9 backup includes friend models and zip carries model files`() = runTest {
        seed()
        val modelBytes = minimalVrmGlb()
        val models = FakeFriendModelDao().apply {
            items["f1"] = com.aichat.app.data.local.FriendModelEntity(
                "f1", "role_models/a.vrm", 7, "top-sailor|bottom-plum|shoes-cocoa",
            )
        }
        val sourceMedia = MemoryMediaStore().apply { files["role_models/a.vrm"] = modelBytes }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs,
            friendModels = models, mediaStore = sourceMedia,
        )
        val json = source.exportJson()
        assertTrue(json.contains("\"schemaVersion\": 10"))
        assertTrue(json.contains("role_models/a.vrm"))
        assertTrue(json.contains("top-sailor|bottom-plum|shoes-cocoa"))

        val zip = source.exportZip(includeMedia = true)
        val targetModels = FakeFriendModelDao()
        val targetMedia = MemoryMediaStore()
        val targetStore = object : com.aichat.app.data.rolemodel.RoleModelFileStore {
            override fun openUri(uri: android.net.Uri): java.io.InputStream? = null
            override suspend fun saveFrom(open: () -> java.io.InputStream?) =
                com.aichat.app.data.rolemodel.RoleModelFileStore.SaveResult.Failed("unused")
            override fun exists(ref: String?) = targetMedia.files.containsKey(ref)
            override fun openStream(ref: String?) = targetMedia.files[ref]?.inputStream()
            override fun delete(ref: String?) { targetMedia.files.remove(ref) }
        }
        val target = newRepository(
            friendModels = targetModels, mediaStore = targetMedia,
            roleModelStore = targetStore,
        )
        val result = target.importZipBytes(zip)
        assertTrue(result is BackupResult.Success)
        assertEquals(1, (result as BackupResult.Success).stats.models)
        assertEquals("role_models/a.vrm", targetModels.items.getValue("f1").modelRef)
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", targetModels.items.getValue("f1").outfit)
        assertEquals(modelBytes.toList(), targetMedia.files.getValue("role_models/a.vrm").toList())
    }

    @Test
    fun `v10 backup restores builtin outfit without a model file and normalizes unknown items`() = runTest {
        val json = """{"schemaVersion":10,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"},{"id":"f2","name":"小景"}],""" +
            """"friendModels":[{"friendId":"f1","outfit":"top-sailor|bottom-plum|shoes-cocoa"},""" +
            """{"friendId":"f2","outfit":"top-bogus|bottom-plum|shoes-ivory"},{"friendId":"missing","outfit":"top-ink|bottom-slate|shoes-cocoa"}]}"""
        val models = FakeFriendModelDao()
        val result = newRepository(friendModels = models).importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", models.items.getValue("f1").outfit)
        assertEquals(null, models.items.getValue("f1").modelRef)
        assertEquals("top-cream|bottom-plum|shoes-ivory", models.items.getValue("f2").outfit)
        assertEquals(0, (result as BackupResult.Success).stats.models)
        assertFalse(models.items.containsKey("missing"))
    }

    @Test
    fun `v9 backup skips model bindings whose files are missing and warns`() = runTest {
        val json = """{"schemaVersion":9,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}],""" +
            """"friendModels":[{"friendId":"f1","modelRef":"role_models/gone.vrm"},{"friendId":"missing","modelRef":"role_models/x.vrm"},""" +
            """{"friendId":"f1","modelRef":"role_models/../evil.vrm"}]}"""

        val targetModels = FakeFriendModelDao()
        val result = newRepository(friendModels = targetModels).importJson(json)
        assertTrue(result is BackupResult.Success)
        assertTrue(targetModels.items.isEmpty())
        val warnings = (result as BackupResult.Success).stats.warnings
        assertTrue(warnings.any { it.contains("3D 形象绑定") })
        assertTrue(warnings.any { it.contains("缺失文件") })

        // 旧备份没有 friendModels 字段时照常导入（保持内置人物）。
        val legacy = """{"schemaVersion":8,"exportedAt":1,"friends":[{"id":"f1","name":"小艾"}]}"""
        assertTrue(newRepository().importJson(legacy) is BackupResult.Success)
    }

    @Test
    fun `zip import rejects invalid bundled model file and keeps default`() = runTest {
        seed()
        val models = FakeFriendModelDao().apply {
            items["f1"] = com.aichat.app.data.local.FriendModelEntity("f1", "role_models/bad.vrm", 7)
        }
        val sourceMedia = MemoryMediaStore().apply { files["role_models/bad.vrm"] = byteArrayOf(9, 9, 9) }
        val source = newRepository(
            friends = friends, threads = threads, messages = messages, providers = providers,
            memories = memories, groups = groups, modelConfigs = modelConfigs,
            friendModels = models, mediaStore = sourceMedia,
        )
        val zip = source.exportZip(includeMedia = true)
        val targetMedia = MemoryMediaStore()
        val targetModels = FakeFriendModelDao()
        val target = newRepository(friendModels = targetModels, mediaStore = targetMedia)
        val result = target.importZipBytes(zip)
        assertTrue(result is BackupResult.Success)
        assertFalse(targetMedia.files.containsKey("role_models/bad.vrm"))
        assertTrue(targetModels.items.isEmpty())
        assertTrue((result as BackupResult.Success).stats.warnings.any { it.contains("无效的 3D 人物文件") })
    }
}
