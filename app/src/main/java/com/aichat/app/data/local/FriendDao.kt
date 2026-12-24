package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FriendDao {
    @Query("SELECT * FROM friends ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<FriendEntity>>

    @Query("SELECT * FROM friends ORDER BY createdAt ASC")
    suspend fun listAll(): List<FriendEntity>

    @Query("SELECT * FROM friends WHERE id = :id")
    suspend fun findById(id: String): FriendEntity?

    @Query("SELECT COUNT(*) FROM friends")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(entity: FriendEntity)

    @Query("DELETE FROM friends WHERE id = :id")
    suspend fun delete(id: String)
}
