package com.aichat.app.data.repository

import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.domain.model.Memory
import com.aichat.app.domain.model.MemoryScope
import com.aichat.app.domain.model.MemorySource
import com.aichat.app.domain.prompt.MemoryRecall
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepository @Inject constructor(
    private val dao: MemoryDao,
) {
    val memories: Flow<List<Memory>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    val globalMemories: Flow<List<Memory>> = dao.observeGlobal().map { list -> list.map { it.toDomain() } }

    fun memoriesFor(friendId: String): Flow<List<Memory>> =
        dao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    suspend fun all(): List<Memory> = dao.listAll().map { it.toDomain() }

    /** 当前启用的记忆（未排序），用于上下文等需要全部文本的场景；包含全局记忆。 */
    suspend fun enabledTexts(friendId: String): List<String> =
        dao.listEnabledForFriend(friendId).map { it.content }

    /**
     * 按关键词、重要度、最近使用与预算召回记忆（好友独立 + 全局）：去重后最多 [MemoryRecall.MAX_MEMORIES] 条；
     * 被选中的记忆会更新最近使用时间与次数，供后续召回加权。
     */
    suspend fun recall(
        friendId: String,
        query: String,
        budgetTokens: Int = MemoryRecall.DEFAULT_BUDGET_TOKENS,
        now: Long = System.currentTimeMillis(),
    ): List<String> {
        val enabled = dao.listEnabledForFriend(friendId)
        if (enabled.isEmpty()) return emptyList()
        val deduped = MemoryRecall.dedupe(enabled)
        val chosen = MemoryRecall.select(deduped, query, budgetTokens = budgetTokens, now = now)
        if (chosen.isNotEmpty()) {
            runCatching { dao.markUsed(chosen.map { it.id }, now) }
        }
        return chosen.map { it.content }
    }

    /** 仅返回「本轮会被注入」的记忆及其分数，用于界面展示本轮实际命中的记忆。 */
    suspend fun recallEntities(
        friendId: String,
        query: String,
        budgetTokens: Int = MemoryRecall.DEFAULT_BUDGET_TOKENS,
    ): List<Memory> {
        val enabled = MemoryRecall.dedupe(dao.listEnabledForFriend(friendId))
        return MemoryRecall.select(enabled, query, budgetTokens = budgetTokens).map { it.toDomain() }
    }

    suspend fun add(
        friendId: String,
        content: String,
        source: MemorySource,
        importance: Int = 3,
        scope: MemoryScope = MemoryScope.FRIEND,
    ): Memory {
        val now = System.currentTimeMillis()
        val clean = content.trim()
        // 同作用域与所属好友下相同内容的记忆不重复写入，保留原有重要度与使用记录。
        val scopeValue = if (scope == MemoryScope.GLOBAL) "GLOBAL" else "friend"
        dao.findByContent(friendId, clean, scopeValue)?.let { return it.toDomain() }
        val entity = MemoryEntity(
            id = UUID.randomUUID().toString(),
            friendId = friendId,
            content = clean,
            source = source.name,
            enabled = true,
            createdAt = now,
            updatedAt = now,
            importance = importance.coerceIn(1, 5),
            scope = scopeValue,
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun addAll(friendId: String, contents: List<String>, source: MemorySource): List<Memory> =
        contents.map { it.trim() }.filter { it.isNotBlank() }.distinct().map { add(friendId, it, source) }

    suspend fun update(id: String, content: String, enabled: Boolean, importance: Int? = null) {
        val existing = dao.findById(id) ?: return
        dao.upsert(
            existing.copy(
                content = content.trim(),
                enabled = enabled,
                importance = (importance ?: existing.importance).coerceIn(1, 5),
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun setImportance(id: String, importance: Int) {
        val existing = dao.findById(id) ?: return
        dao.upsert(existing.copy(importance = importance.coerceIn(1, 5), updatedAt = System.currentTimeMillis()))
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
        importance = importance,
        lastUsedAt = lastUsedAt,
        useCount = useCount,
        scope = if (scope == "GLOBAL") MemoryScope.GLOBAL else MemoryScope.FRIEND,
    )
}
