package com.aichat.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** 默认空实现：仅用于不关心 3D 模型绑定的测试构造，生产由 Hilt 注入真实 DAO。 */
object FriendModelDaoStub : FriendModelDao {
    override suspend fun findById(friendId: String): FriendModelEntity? = null
    override fun observeByFriend(friendId: String): Flow<FriendModelEntity?> = flowOf(null)
    override suspend fun listAll(): List<FriendModelEntity> = emptyList()
    override suspend fun upsert(entity: FriendModelEntity) {}
    override suspend fun upsertAll(items: List<FriendModelEntity>) {}
    override suspend fun delete(friendId: String) {}
}
