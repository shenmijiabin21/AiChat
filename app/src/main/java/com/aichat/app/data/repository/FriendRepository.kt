package com.aichat.app.data.repository

import com.aichat.app.data.local.BuiltinFriends
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FriendRepository @Inject constructor(
    private val friendDao: FriendDao,
    private val threadDao: ThreadDao,
    private val messageDao: MessageDao,
    private val memoryDao: com.aichat.app.data.local.MemoryDao,
    private val avatarStore: com.aichat.app.data.avatar.AvatarStore,
    private val groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
) {
    val friends: Flow<List<Friend>> = friendDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun get(id: String): Friend? = friendDao.findById(id)?.toDomain()

    /** 首次启动时灌入内置预设好友，并为他们创建私聊线程与开场白消息。 */
    suspend fun seedBuiltinIfEmpty() {
        if (friendDao.count() > 0) return
        BuiltinFriends.presets.forEach { preset ->
            val now = System.currentTimeMillis()
            val friend = FriendEntity(
                id = preset.id,
                name = preset.name,
                avatar = preset.avatar,
                signature = preset.signature,
                status = "online",
                systemPrompt = preset.systemPrompt,
                greeting = preset.greeting,
                temperature = preset.temperature,
                isBuiltin = true,
                createdAt = now,
                updatedAt = now,
            )
            friendDao.upsert(friend)
            val threadId = ensurePrivateThread(friend)
            if (preset.greeting.isNotBlank()) {
                messageDao.upsert(
                    com.aichat.app.data.local.MessageEntity(
                        id = UUID.randomUUID().toString(),
                        threadId = threadId,
                        senderType = MessageSender.FRIEND.name,
                        senderFriendId = friend.id,
                        content = preset.greeting,
                        status = MessageStatus.COMPLETE.name,
                        createdAt = now,
                    )
                )
                threadDao.updateLastMessage(threadId, preset.greeting, now, incrementUnread = false)
            }
        }
    }

    suspend fun save(
        id: String?,
        name: String,
        avatar: String,
        signature: String,
        systemPrompt: String,
        greeting: String,
        temperature: Float?,
        topP: Float?,
        maxTokens: Int?,
        providerId: String?,
        model: String?,
    ): Friend {
        val existing = id?.let { friendDao.findById(it) }
        val now = System.currentTimeMillis()
        val entity = FriendEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            avatar = avatar.trim().ifBlank { "🙂" },
            signature = signature.trim(),
            status = existing?.status ?: "online",
            systemPrompt = systemPrompt.trim(),
            greeting = greeting.trim(),
            temperature = temperature,
            topP = topP,
            maxTokens = maxTokens,
            providerId = providerId?.takeIf { it.isNotBlank() },
            model = model?.takeIf { it.isNotBlank() },
            isBuiltin = existing?.isBuiltin ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        friendDao.upsert(entity)
        val threadId = ensurePrivateThread(entity)
        if (existing == null && greeting.isNotBlank()) {
            messageDao.upsert(
                com.aichat.app.data.local.MessageEntity(
                    id = UUID.randomUUID().toString(),
                    threadId = threadId,
                    senderType = MessageSender.FRIEND.name,
                    senderFriendId = entity.id,
                    content = greeting.trim(),
                    status = MessageStatus.COMPLETE.name,
                    createdAt = now,
                )
            )
            threadDao.updateLastMessage(threadId, greeting.trim(), now, incrementUnread = false)
        }
        return entity.toDomain()
    }

    /** 确保好友存在一个私聊线程，返回线程 id。 */
    suspend fun ensurePrivateThread(friend: FriendEntity): String {
        threadDao.findPrivateByFriend(friend.id)?.let { return it.id }
        val thread = ThreadEntity(
            id = UUID.randomUUID().toString(),
            type = "PRIVATE",
            friendId = friend.id,
            title = friend.name,
            lastMessagePreview = null,
            lastMessageAt = System.currentTimeMillis(),
            createdAt = System.currentTimeMillis(),
        )
        threadDao.upsert(thread)
        return thread.id
    }

    suspend fun delete(id: String) {
        val friend = friendDao.findById(id) ?: return
        threadDao.findPrivateByFriend(id)?.let { thread ->
            messageDao.deleteByThread(thread.id)
            threadDao.delete(thread.id)
        }
        memoryDao.deleteByFriend(friend.id)
        // 从所有群聊中移除该好友，避免群里残留已删除的成员。
        groupMemberDao.deleteByFriend(friend.id)
        avatarStore.delete(friend.avatar)
        friendDao.delete(friend.id)
    }
}
