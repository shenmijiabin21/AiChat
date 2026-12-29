package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * 好友与 3D 角色模型的绑定（Room v14）：
 * modelRef 指向应用私有目录 filesDir/role_models/ 下的 VRM 文件；
 * 无记录或 modelRef 为空表示使用内置默认人物。
 * outfit 为内置人物的单品穿搭规范键（见 RoleOutfit）；null 表示默认穿搭。
 */
@Entity(
    tableName = "friend_models",
    indices = [Index(value = ["modelRef"])],
)
data class FriendModelEntity(
    @PrimaryKey val friendId: String,
    val modelRef: String? = null,
    val updatedAt: Long,
    val outfit: String? = null,
)

@Dao
interface FriendModelDao {
    @Query("SELECT * FROM friend_models WHERE friendId = :friendId")
    suspend fun findById(friendId: String): FriendModelEntity?

    @Query("SELECT * FROM friend_models WHERE friendId = :friendId")
    fun observeByFriend(friendId: String): Flow<FriendModelEntity?>

    @Query("SELECT * FROM friend_models")
    suspend fun listAll(): List<FriendModelEntity>

    @Upsert
    suspend fun upsert(entity: FriendModelEntity)

    @Upsert
    suspend fun upsertAll(items: List<FriendModelEntity>)

    @Query("DELETE FROM friend_models WHERE friendId = :friendId")
    suspend fun delete(friendId: String)
}
