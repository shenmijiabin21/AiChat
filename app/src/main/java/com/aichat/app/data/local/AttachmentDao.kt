package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments ORDER BY createdAt ASC, rowid ASC")
    fun observeAll(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE messageId = :messageId ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByMessage(messageId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE messageId IN (:messageIds) ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByMessages(messageIds: List<String>): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun findById(id: String): AttachmentEntity?

    @Query("SELECT * FROM attachments")
    suspend fun listAll(): List<AttachmentEntity>

    @Upsert
    suspend fun upsertAll(items: List<AttachmentEntity>)

    @Query("DELETE FROM attachments WHERE messageId = :messageId")
    suspend fun deleteByMessage(messageId: String)

    /** 返回被删除附件的路径，供上层清理私有目录文件。 */
    @Query("SELECT filePath FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE threadId = :threadId)")
    suspend fun pathsByThread(threadId: String): List<String>

    @Query("DELETE FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE threadId = :threadId)")
    suspend fun deleteByThread(threadId: String)

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun delete(id: String)
}
