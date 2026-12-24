package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers ORDER BY createdAt ASC")
    suspend fun listAll(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE isEnabled = 1 ORDER BY createdAt ASC LIMIT 1")
    suspend fun findFirstEnabled(): ProviderEntity?

    @Query("SELECT * FROM providers WHERE id = :id")
    suspend fun findById(id: String): ProviderEntity?

    @Upsert
    suspend fun upsert(entity: ProviderEntity)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun delete(id: String)
}
