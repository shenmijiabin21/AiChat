package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageCardDao {
    @Query("SELECT * FROM message_cards WHERE threadId = :threadId ORDER BY createdAt ASC, rowid ASC")
    fun observeByThread(threadId: String): Flow<List<MessageCardEntity>>

    @Query("SELECT * FROM message_cards WHERE threadId = :threadId ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByThread(threadId: String): List<MessageCardEntity>

    @Query("SELECT * FROM message_cards WHERE messageId = :messageId ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByMessage(messageId: String): List<MessageCardEntity>

    @Query("SELECT * FROM message_cards WHERE messageId IN (:messageIds) ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByMessages(messageIds: List<String>): List<MessageCardEntity>

    @Query("SELECT * FROM message_cards WHERE cardId = :cardId")
    suspend fun findById(cardId: String): MessageCardEntity?

    @Query("SELECT * FROM message_cards")
    suspend fun listAll(): List<MessageCardEntity>

    @Query("SELECT COUNT(*) FROM message_cards WHERE messageId = :messageId")
    suspend fun countByMessage(messageId: String): Int

    @Upsert
    suspend fun upsert(entity: MessageCardEntity)

    @Upsert
    suspend fun upsertAll(items: List<MessageCardEntity>)

    /** 原子状态迁移：只有仍为 PENDING 时才写入结果，保证重复点击/重建只生效一次。 */
    @Query(
        "UPDATE message_cards SET state = :state, resultJson = :resultJson, updatedAt = :updatedAt " +
            "WHERE cardId = :cardId AND state = 'PENDING'"
    )
    suspend fun settleIfPending(cardId: String, state: String, resultJson: String, updatedAt: Long): Int

    @Query("DELETE FROM message_cards WHERE messageId = :messageId")
    suspend fun deleteByMessage(messageId: String)

    @Query("DELETE FROM message_cards WHERE threadId = :threadId")
    suspend fun deleteByThread(threadId: String)
}

object MessageCardDaoStub : MessageCardDao {
    override fun observeByThread(threadId: String): Flow<List<MessageCardEntity>> = kotlinx.coroutines.flow.emptyFlow()
    override suspend fun listByThread(threadId: String): List<MessageCardEntity> = emptyList()
    override suspend fun listByMessage(messageId: String): List<MessageCardEntity> = emptyList()
    override suspend fun listByMessages(messageIds: List<String>): List<MessageCardEntity> = emptyList()
    override suspend fun findById(cardId: String): MessageCardEntity? = null
    override suspend fun listAll(): List<MessageCardEntity> = emptyList()
    override suspend fun countByMessage(messageId: String): Int = 0
    override suspend fun upsert(entity: MessageCardEntity) {}
    override suspend fun upsertAll(items: List<MessageCardEntity>) {}
    override suspend fun settleIfPending(cardId: String, state: String, resultJson: String, updatedAt: Long): Int = 0
    override suspend fun deleteByMessage(messageId: String) {}
    override suspend fun deleteByThread(threadId: String) {}
}
