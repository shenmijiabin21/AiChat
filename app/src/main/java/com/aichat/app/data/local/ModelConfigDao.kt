package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface ModelConfigDao {
    @Query("SELECT * FROM model_configs WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun find(providerId: String, modelId: String): ModelConfigEntity?

    @Query("SELECT * FROM model_configs WHERE providerId = :providerId")
    suspend fun listByProvider(providerId: String): List<ModelConfigEntity>

    @Query("SELECT * FROM model_configs")
    suspend fun listAll(): List<ModelConfigEntity>

    @Upsert
    suspend fun upsert(entity: ModelConfigEntity)

    @Query("DELETE FROM model_configs WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun delete(providerId: String, modelId: String)

    @Query("DELETE FROM model_configs WHERE providerId = :providerId")
    suspend fun deleteByProvider(providerId: String)
}
