package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreadDao {
    @Query("SELECT * FROM threads ORDER BY pinned DESC, lastMessageAt DESC")
    fun observeAll(): Flow<List<ThreadEntity>>

    @Query("SELECT * FROM threads ORDER BY pinned DESC, lastMessageAt DESC")
    suspend fun listAll(): List<ThreadEntity>

    /** 私聊主会话：同一好友优先取 kind=PRIMARY，历史数据回退到最早的 PRIVATE。 */
    @Query(
        "SELECT * FROM threads WHERE friendId = :friendId AND type = 'PRIVATE' " +
            "ORDER BY CASE WHEN kind = 'PRIMARY' THEN 0 ELSE 1 END, createdAt ASC, rowid ASC LIMIT 1"
    )
    suspend fun findPrivateByFriend(friendId: String): ThreadEntity?

    /** 好友名下的全部会话（主私聊 + 话题），按更新时间倒序；用于会话/话题列表。 */
    @Query("SELECT * FROM threads WHERE friendId = :friendId ORDER BY updatedAt DESC, lastMessageAt DESC")
    suspend fun listByFriend(friendId: String): List<ThreadEntity>

    @Query("SELECT * FROM threads WHERE parentThreadId = :parentThreadId AND archived = 0 ORDER BY updatedAt DESC, lastMessageAt DESC")
    suspend fun listTopics(parentThreadId: String): List<ThreadEntity>

    @Query("SELECT * FROM threads WHERE parentThreadId = :parentThreadId ORDER BY archived ASC, updatedAt DESC")
    suspend fun listTopicsIncludingArchived(parentThreadId: String): List<ThreadEntity>

    @Query("SELECT * FROM threads WHERE id = :id")
    suspend fun findById(id: String): ThreadEntity?

    @Upsert
    suspend fun upsert(entity: ThreadEntity)

    /** 更新预览；active 由调用方判断（当前是否前台可见/是否应计入未读）。 */
    @Query("UPDATE threads SET lastMessagePreview = :preview, lastMessageAt = :at, updatedAt = :at, unreadCount = CASE WHEN :incrementUnread THEN unreadCount + 1 ELSE unreadCount END WHERE id = :threadId")
    suspend fun updateLastMessage(threadId: String, preview: String, at: Long, incrementUnread: Boolean)

    /** 一次事务内重建预览与未读：预览取有效最后消息，AI 有效回复且非前台时未读 +1。 */
    @Query(
        "UPDATE threads SET lastMessagePreview = :preview, lastMessageAt = :at, updatedAt = :at, " +
            "unreadCount = CASE WHEN :incrementUnread THEN unreadCount + 1 ELSE 0 END WHERE id = :threadId"
    )
    suspend fun updatePreviewAndUnread(threadId: String, preview: String, at: Long, incrementUnread: Boolean)

    @Query("UPDATE threads SET unreadCount = 0 WHERE id = :threadId")
    suspend fun markRead(threadId: String)

    @Query("UPDATE threads SET pinned = :pinned, updatedAt = :now WHERE id = :threadId")
    suspend fun setPinned(threadId: String, pinned: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE threads SET muted = :muted, updatedAt = :now WHERE id = :threadId")
    suspend fun setMuted(threadId: String, muted: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE threads SET title = :title, updatedAt = :now WHERE id = :threadId")
    suspend fun setTitle(threadId: String, title: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE threads SET summary = :summary WHERE id = :threadId")
    suspend fun setSummary(threadId: String, summary: String)

    @Query("UPDATE threads SET summary = :summary, compressedUpToMessageId = :cursor WHERE id = :threadId")
    suspend fun setSummaryWithCursor(threadId: String, summary: String, cursor: String?)

    @Query("UPDATE threads SET summaryProviderId = :providerId, summaryModel = :model WHERE id = :threadId")
    suspend fun setSummaryModel(threadId: String, providerId: String?, model: String?)

    /** 作废摘要：旧消息被编辑/删除或游标失效时清空摘要与游标，避免陈旧事实进入上下文。 */
    @Query("UPDATE threads SET summary = NULL, compressedUpToMessageId = NULL WHERE id = :threadId")
    suspend fun clearSummary(threadId: String)

    @Query("UPDATE threads SET archived = :archived, updatedAt = :now WHERE id = :threadId")
    suspend fun setArchived(threadId: String, archived: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE threads SET draft = :draft WHERE id = :threadId")
    suspend fun setDraft(threadId: String, draft: String?)

    @Query("UPDATE threads SET shareMemories = :share WHERE id = :threadId")
    suspend fun setShareMemories(threadId: String, share: Boolean)

    @Query("UPDATE threads SET backgroundRef = :ref WHERE id = :threadId")
    suspend fun setBackgroundRef(threadId: String, ref: String?)

    @Query("UPDATE threads SET accentColor = :color WHERE id = :threadId")
    suspend fun setAccentColor(threadId: String, color: Int?)

    @Query("UPDATE threads SET includeHistoryImages = :include WHERE id = :threadId")
    suspend fun setIncludeHistoryImages(threadId: String, include: Boolean)

    @Query("UPDATE threads SET maxReplyPerRound = :limit WHERE id = :threadId")
    suspend fun setMaxReplyPerRound(threadId: String, limit: Int?)

    @Query("DELETE FROM threads WHERE id = :threadId")
    suspend fun delete(threadId: String)

    @Query("DELETE FROM threads WHERE parentThreadId = :parentThreadId")
    suspend fun deleteTopics(parentThreadId: String)
}
