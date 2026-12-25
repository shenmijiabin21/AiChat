package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.GroupMemberDao
import com.aichat.app.data.local.GroupMemberEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.ThreadType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class GroupDetail(
    val threadId: String,
    val title: String,
    val members: List<Friend>,
    /** 本轮最多回复人数；null 表示使用默认上限。 */
    val maxReplyPerRound: Int? = null,
)

/**
 * 群聊的会话与成员管理。群会话本身存在 threads 表（type = GROUP，friendId 为空），
 * 成员关系存 group_members（有序）。群消息仍是 messages 表，senderFriendId 区分发言的好友。
 */
@Singleton
class GroupRepository @Inject constructor(
    private val threadDao: ThreadDao,
    private val groupMemberDao: GroupMemberDao,
    private val friendDao: FriendDao,
    private val messageDao: MessageDao,
    private val tx: com.aichat.app.data.local.TransactionRunner = com.aichat.app.data.local.DirectTransactionRunner,
    private val attachmentDao: com.aichat.app.data.local.AttachmentDao = com.aichat.app.data.local.AttachmentDaoStub,
    private val attachmentStore: com.aichat.app.data.attachment.AttachmentStore? = null,
    private val messageCardDao: com.aichat.app.data.local.MessageCardDao = com.aichat.app.data.local.MessageCardDaoStub,
    private val cardActionReceiptDao: com.aichat.app.data.local.CardActionReceiptDao = com.aichat.app.data.local.CardActionReceiptDaoStub,
) {
    fun groupDetail(threadId: String): Flow<GroupDetail?> =
        groupMemberDao.observeByThread(threadId).map { members ->
            val thread = threadDao.findById(threadId) ?: return@map null
            val friends = members.mapNotNull { member -> friendDao.findById(member.friendId)?.toDomain() }
            GroupDetail(threadId = threadId, title = thread.title ?: "群聊", members = friends, maxReplyPerRound = thread.maxReplyPerRound)
        }

    suspend fun members(threadId: String): List<Friend> =
        groupMemberDao.listByThread(threadId).mapNotNull { friendDao.findById(it.friendId)?.toDomain() }

    suspend fun detail(threadId: String): GroupDetail? {
        val thread = threadDao.findById(threadId) ?: return null
        return GroupDetail(threadId, thread.title ?: "群聊", members(threadId), thread.maxReplyPerRound)
    }

    suspend fun setMaxReplyPerRound(threadId: String, limit: Int?) {
        val clean = limit?.takeIf { it > 0 }?.coerceAtMost(MAX_REPLY_LIMIT)
        threadDao.setMaxReplyPerRound(threadId, clean)
    }

    /** 创建群聊并返回 threadId。至少需要 1 个成员。 */
    suspend fun createGroup(title: String, memberIds: List<String>): String {
        val now = System.currentTimeMillis()
        val threadId = UUID.randomUUID().toString()
        val cleanTitle = title.trim().ifBlank { defaultTitle(memberIds) }
        threadDao.upsert(
            ThreadEntity(
                id = threadId,
                type = ThreadType.GROUP,
                friendId = null,
                title = cleanTitle,
                lastMessagePreview = null,
                lastMessageAt = now,
                createdAt = now,
            )
        )
        setMembers(threadId, memberIds)
        return threadId
    }

    suspend fun renameGroup(threadId: String, title: String) {
        if (title.isBlank()) return
        threadDao.setTitle(threadId, title.trim())
    }

    suspend fun addMember(threadId: String, friendId: String) {
        val existing = groupMemberDao.listByThread(threadId)
        if (existing.any { it.friendId == friendId }) return
        val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        groupMemberDao.upsertAll(listOf(GroupMemberEntity(threadId, friendId, nextOrder)))
    }

    suspend fun removeMember(threadId: String, friendId: String) {
        groupMemberDao.delete(threadId, friendId)
    }

    /** 整体替换成员列表，保持传入顺序。 */
    suspend fun setMembers(threadId: String, memberIds: List<String>) {
        val distinct = memberIds.distinct()
        groupMemberDao.deleteByThread(threadId)
        groupMemberDao.upsertAll(distinct.mapIndexed { index, id -> GroupMemberEntity(threadId, id, index) })
    }

    /** 删除群聊及其消息、附件、收藏与成员关系（单事务回滚）。 */
    suspend fun deleteGroup(threadId: String) {
        val paths = tx.run {
            val removed = attachmentDao.pathsByThread(threadId)
            attachmentDao.deleteByThread(threadId)
            cardActionReceiptDao.deleteByThread(threadId)
            messageCardDao.deleteByThread(threadId)
            messageDao.deleteByThread(threadId)
            groupMemberDao.deleteByThread(threadId)
            threadDao.delete(threadId)
            removed
        }
        paths.forEach { attachmentStore?.delete(it) }
    }

    companion object {
        const val MAX_REPLY_LIMIT = 20
    }

    /** 好友被删除时，把他从所有群里移除。 */
    suspend fun removeFriendFromAllGroups(friendId: String) = groupMemberDao.deleteByFriend(friendId)

    private suspend fun defaultTitle(memberIds: List<String>): String {
        val names = memberIds.take(3).mapNotNull { friendDao.findById(it)?.name }
        return if (names.isEmpty()) "群聊" else names.joinToString("、") + "的群"
    }
}
