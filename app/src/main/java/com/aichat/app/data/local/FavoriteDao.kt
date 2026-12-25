package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY createdAt DESC")
    suspend fun listAll(): List<FavoriteEntity>

    @Query("SELECT * FROM favorites WHERE messageId = :messageId LIMIT 1")
    suspend fun findByMessage(messageId: String): FavoriteEntity?

    @Query("SELECT * FROM favorites WHERE id = :id")
    suspend fun findById(id: String): FavoriteEntity?

    @Upsert
    suspend fun upsert(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM favorites WHERE messageId = :messageId")
    suspend fun deleteByMessage(messageId: String)

    @Query("DELETE FROM favorites WHERE threadId = :threadId")
    suspend fun deleteByThread(threadId: String)
}
