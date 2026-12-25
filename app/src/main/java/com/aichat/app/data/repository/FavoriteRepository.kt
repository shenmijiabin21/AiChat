package com.aichat.app.data.repository

import com.aichat.app.data.local.Favorite
import com.aichat.app.data.local.FavoriteDao
import com.aichat.app.data.local.FavoriteEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 收藏消息：保存内容快照，原消息被删除/编辑后仍可查看；同一条消息不重复收藏。 */
@Singleton
class FavoriteRepository @Inject constructor(
    private val dao: FavoriteDao,
) {
    val favorites: Flow<List<Favorite>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun all(): List<Favorite> = dao.listAll().map { it.toDomain() }

    suspend fun isFavorite(messageId: String): Boolean = dao.findByMessage(messageId) != null

    /** 收藏一条消息；已收藏时返回已有收藏。 */
    suspend fun add(
        messageId: String,
        threadId: String,
        senderType: String,
        senderName: String?,
        content: String,
        note: String? = null,
    ): Favorite {
        dao.findByMessage(messageId)?.let { return it.toDomain() }
        val entity = FavoriteEntity(
            id = UUID.randomUUID().toString(),
            messageId = messageId,
            threadId = threadId,
            senderType = senderType,
            senderName = senderName,
            content = content,
            note = note?.takeIf { it.isNotBlank() },
            createdAt = System.currentTimeMillis(),
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun updateNote(id: String, note: String?) {
        val existing = dao.findById(id) ?: return
        dao.upsert(existing.copy(note = note?.takeIf { it.isNotBlank() }))
    }

    suspend fun remove(id: String) = dao.delete(id)

    suspend fun removeByMessage(messageId: String) = dao.deleteByMessage(messageId)

    private fun FavoriteEntity.toDomain() = Favorite(
        id = id,
        messageId = messageId,
        threadId = threadId,
        senderType = senderType,
        senderName = senderName,
        content = content,
        note = note,
        createdAt = createdAt,
    )
}
