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

    /** 私聊主会话：同一好友可能因历史数据存在多条会话，优先取最早创建的 PRIMARY。 */
    @Query("SELECT * FROM threads WHERE friendId = :friendId AND type = 'PRIVATE' ORDER BY createdAt ASC, rowid ASC LIMIT 1")
    suspend fun findPrivateByFriend(friendId: String): ThreadEntity?

    @Query("SELECT * FROM threads WHERE id = :id")
    suspend fun findById(id: String): ThreadEntity?

    @Upsert
    suspend fun upsert(entity: ThreadEntity)

    /** 更新预览；active 由调用方判断（当前是否前台可见/是否应计入未读）。 */
    @Query("UPDATE threads SET lastMessagePreview = :preview, lastMessageAt = :at, unreadCount = CASE WHEN :incrementUnread THEN unreadCount + 1 ELSE unreadCount END WHERE id = :threadId")
    suspend fun updateLastMessage(threadId: String, preview: String, at: Long, incrementUnread: Boolean)

    /** 一次事务内重建预览与未读：预览取有效最后消息，AI 有效回复且非前台时未读 +1。 */
    @Query(
        "UPDATE threads SET lastMessagePreview = :preview, lastMessageAt = :at, " +
            "unreadCount = CASE WHEN :incrementUnread THEN unreadCount + 1 ELSE 0 END WHERE id = :threadId"
    )
    suspend fun updatePreviewAndUnread(threadId: String, preview: String, at: Long, incrementUnread: Boolean)

    @Query("UPDATE threads SET unreadCount = 0 WHERE id = :threadId")
    suspend fun markRead(threadId: String)

    @Query("UPDATE threads SET pinned = :pinned WHERE id = :threadId")
    suspend fun setPinned(threadId: String, pinned: Boolean)

    @Query("UPDATE threads SET muted = :muted WHERE id = :threadId")
    suspend fun setMuted(threadId: String, muted: Boolean)

    @Query("UPDATE threads SET title = :title WHERE id = :threadId")
    suspend fun setTitle(threadId: String, title: String)

    @Query("UPDATE threads SET summary = :summary WHERE id = :threadId")
    suspend fun setSummary(threadId: String, summary: String)

    @Query("UPDATE threads SET summary = :summary, compressedUpToMessageId = :cursor WHERE id = :threadId")
    suspend fun setSummaryWithCursor(threadId: String, summary: String, cursor: String?)

    @Query("UPDATE threads SET summaryProviderId = :providerId, summaryModel = :model WHERE id = :threadId")
    suspend fun setSummaryModel(threadId: String, providerId: String?, model: String?)

    /** 作废摘要：旧消息被编辑/删除或游标失效时清空摘要与游标，避免陈旧事实进入上下文。 */
    @Query("UPDATE threads SET summary = NULL, compressedUpToMessageId = NULL WHERE id = :threadId")
    suspend fun clearSummary(threadId: String)

    @Query("DELETE FROM threads WHERE id = :threadId")
    suspend fun delete(threadId: String)
}
