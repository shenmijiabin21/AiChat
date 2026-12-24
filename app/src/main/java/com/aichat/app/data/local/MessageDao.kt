package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE threadId = :threadId ORDER BY createdAt ASC, rowid ASC")
    fun observeByThread(threadId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY createdAt ASC, rowid ASC")
    suspend fun listAll(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE threadId = :threadId ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByThread(threadId: String): List<MessageEntity>

    /** 只取指定线程最近的 [limit] 条消息，按时间升序返回；用于上下文组装，避免长会话全量读取。 */
    @Query(
        "SELECT * FROM (" +
            "SELECT *, rowid AS _rid FROM messages WHERE threadId = :threadId " +
            "ORDER BY createdAt DESC, _rid DESC LIMIT :limit" +
            ") ORDER BY createdAt ASC, _rid ASC"
    )
    suspend fun listRecentByThread(threadId: String, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun findById(id: String): MessageEntity?

    @Upsert
    suspend fun upsert(entity: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM messages WHERE threadId = :threadId")
    suspend fun deleteByThread(threadId: String)
}
