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

    @Query("SELECT * FROM threads WHERE friendId = :friendId LIMIT 1")
    suspend fun findPrivateByFriend(friendId: String): ThreadEntity?

    @Query("SELECT * FROM threads WHERE id = :id")
    suspend fun findById(id: String): ThreadEntity?

    @Upsert
    suspend fun upsert(entity: ThreadEntity)

    @Query("UPDATE threads SET lastMessagePreview = :preview, lastMessageAt = :at, unreadCount = CASE WHEN :incrementUnread THEN unreadCount + 1 ELSE unreadCount END WHERE id = :threadId")
    suspend fun updateLastMessage(threadId: String, preview: String, at: Long, incrementUnread: Boolean)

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

    @Query("DELETE FROM threads WHERE id = :threadId")
    suspend fun delete(threadId: String)
}
