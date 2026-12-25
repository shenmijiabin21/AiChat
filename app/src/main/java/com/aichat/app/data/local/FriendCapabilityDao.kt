package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FriendCapabilityDao {
    @Query("SELECT * FROM friend_capabilities WHERE friendId = :friendId ORDER BY capabilityId ASC")
    fun observeByFriend(friendId: String): Flow<List<FriendCapabilityEntity>>

    @Query("SELECT * FROM friend_capabilities WHERE friendId = :friendId ORDER BY capabilityId ASC")
    suspend fun listByFriend(friendId: String): List<FriendCapabilityEntity>

    @Query("SELECT * FROM friend_capabilities")
    suspend fun listAll(): List<FriendCapabilityEntity>

    @Query("SELECT * FROM friend_capabilities WHERE friendId = :friendId AND capabilityId = :capabilityId")
    suspend fun find(friendId: String, capabilityId: String): FriendCapabilityEntity?

    @Upsert
    suspend fun upsert(entity: FriendCapabilityEntity)

    @Upsert
    suspend fun upsertAll(items: List<FriendCapabilityEntity>)

    @Query("DELETE FROM friend_capabilities WHERE friendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}

/** 不关心能力配置的测试构造使用。 */
object FriendCapabilityDaoStub : FriendCapabilityDao {
    override fun observeByFriend(friendId: String): Flow<List<FriendCapabilityEntity>> = kotlinx.coroutines.flow.emptyFlow()
    override suspend fun listByFriend(friendId: String): List<FriendCapabilityEntity> = emptyList()
    override suspend fun listAll(): List<FriendCapabilityEntity> = emptyList()
    override suspend fun find(friendId: String, capabilityId: String): FriendCapabilityEntity? = null
    override suspend fun upsert(entity: FriendCapabilityEntity) {}
    override suspend fun upsertAll(items: List<FriendCapabilityEntity>) {}
    override suspend fun deleteByFriend(friendId: String) {}
}
