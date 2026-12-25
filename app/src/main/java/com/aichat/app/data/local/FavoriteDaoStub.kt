package com.aichat.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** 默认占位实现：仅用于不关心收藏的测试构造，生产由 Hilt 注入真实 DAO。 */
object FavoriteDaoStub : FavoriteDao {
    override fun observeAll(): Flow<List<FavoriteEntity>> = emptyFlow()
    override suspend fun listAll(): List<FavoriteEntity> = emptyList()
    override suspend fun findByMessage(messageId: String): FavoriteEntity? = null
    override suspend fun findById(id: String): FavoriteEntity? = null
    override suspend fun upsert(entity: FavoriteEntity) {}
    override suspend fun delete(id: String) {}
    override suspend fun deleteByMessage(messageId: String) {}
    override suspend fun deleteByThread(threadId: String) {}
}
