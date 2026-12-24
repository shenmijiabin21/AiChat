package com.aichat.app.data.repository

import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.domain.model.Memory
import com.aichat.app.domain.model.MemorySource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepository @Inject constructor(
    private val dao: MemoryDao,
) {
    val memories: Flow<List<Memory>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun memoriesFor(friendId: String): Flow<List<Memory>> =
        dao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    suspend fun all(): List<Memory> = dao.listAll().map { it.toDomain() }

    /** 当前启用的记忆，用于注入上下文。 */
    suspend fun enabledTexts(friendId: String): List<String> =
        dao.observeByFriend(friendId).first().filter { it.enabled }.map { it.content }

    suspend fun add(friendId: String, content: String, source: MemorySource): Memory {
        val now = System.currentTimeMillis()
        val entity = MemoryEntity(
            id = UUID.randomUUID().toString(),
            friendId = friendId,
            content = content.trim(),
            source = source.name,
            enabled = true,
            createdAt = now,
            updatedAt = now,
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun addAll(friendId: String, contents: List<String>, source: MemorySource): List<Memory> =
        contents.map { it.trim() }.filter { it.isNotBlank() }.distinct().map { add(friendId, it, source) }

    suspend fun update(id: String, content: String, enabled: Boolean) {
        val existing = dao.findById(id) ?: return
        dao.upsert(existing.copy(content = content.trim(), enabled = enabled, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        val existing = dao.findById(id) ?: return
        dao.upsert(existing.copy(enabled = enabled, updatedAt = System.currentTimeMillis()))
    }

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun deleteAll(memories: List<Memory>) { memories.forEach { dao.delete(it.id) } }

    suspend fun deleteByFriend(friendId: String) = dao.deleteByFriend(friendId)

    private fun MemoryEntity.toDomain() = Memory(
        id = id,
        friendId = friendId,
        content = content,
        source = MemorySource.fromName(source),
        enabled = enabled,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}
