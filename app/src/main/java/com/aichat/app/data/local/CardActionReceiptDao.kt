package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface CardActionReceiptDao {
    @Query("SELECT * FROM card_action_receipts WHERE actionId = :actionId")
    suspend fun findById(actionId: String): CardActionReceiptEntity?

    @Query("SELECT * FROM card_action_receipts WHERE cardId = :cardId")
    suspend fun listByCard(cardId: String): List<CardActionReceiptEntity>

    @Query("SELECT * FROM card_action_receipts")
    suspend fun listAll(): List<CardActionReceiptEntity>

    @Upsert
    suspend fun upsert(entity: CardActionReceiptEntity)

    @Query("DELETE FROM card_action_receipts WHERE cardId IN (SELECT cardId FROM message_cards WHERE messageId = :messageId)")
    suspend fun deleteByMessage(messageId: String)

    @Query("DELETE FROM card_action_receipts WHERE cardId IN (SELECT cardId FROM message_cards WHERE threadId = :threadId)")
    suspend fun deleteByThread(threadId: String)

    @Query("DELETE FROM card_action_receipts WHERE cardId = :cardId")
    suspend fun deleteByCard(cardId: String)

    @Query("DELETE FROM card_action_receipts WHERE cardId NOT IN (SELECT cardId FROM message_cards)")
    suspend fun deleteOrphans()
}

object CardActionReceiptDaoStub : CardActionReceiptDao {
    override suspend fun findById(actionId: String): CardActionReceiptEntity? = null
    override suspend fun listByCard(cardId: String): List<CardActionReceiptEntity> = emptyList()
    override suspend fun listAll(): List<CardActionReceiptEntity> = emptyList()
    override suspend fun upsert(entity: CardActionReceiptEntity) {}
    override suspend fun deleteByMessage(messageId: String) {}
    override suspend fun deleteByThread(threadId: String) {}
    override suspend fun deleteByCard(cardId: String) {}
    override suspend fun deleteOrphans() {}
}
