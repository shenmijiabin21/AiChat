package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE scope = 'GLOBAL' ORDER BY createdAt DESC")
    fun observeGlobal(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE friendId = :friendId AND scope = 'FRIEND' ORDER BY createdAt DESC")
    fun observeByFriend(friendId: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    suspend fun listAll(): List<MemoryEntity>

    /** 好友可用的启用记忆：好友独立记忆 + 全局记忆（scope = GLOBAL）。 */
    @Query(
        "SELECT * FROM memories WHERE enabled = 1 AND (scope = 'GLOBAL' OR (friendId = :friendId AND scope = 'FRIEND')) " +
            "ORDER BY importance DESC, updatedAt DESC"
    )
    suspend fun listEnabledForFriend(friendId: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE friendId = :friendId AND enabled = 1 ORDER BY importance DESC, updatedAt DESC")
    suspend fun listEnabledByFriend(friendId: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun findById(id: String): MemoryEntity?

    @Query("SELECT * FROM memories WHERE friendId = :friendId AND content = :content AND scope = :scope LIMIT 1")
    suspend fun findByContent(friendId: String, content: String, scope: String = "FRIEND"): MemoryEntity?

    @Upsert
    suspend fun upsert(entity: MemoryEntity)

    @Query("UPDATE memories SET lastUsedAt = :usedAt, useCount = useCount + 1 WHERE id IN (:ids)")
    suspend fun markUsed(ids: List<String>, usedAt: Long)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memories WHERE friendId = :friendId AND scope = 'FRIEND'")
    suspend fun deleteByFriend(friendId: String)
}
