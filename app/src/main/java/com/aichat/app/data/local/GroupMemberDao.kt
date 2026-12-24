package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupMemberDao {
    @Query("SELECT * FROM group_members WHERE threadId = :threadId ORDER BY sortOrder ASC")
    suspend fun listByThread(threadId: String): List<GroupMemberEntity>

    @Query("SELECT * FROM group_members WHERE threadId = :threadId ORDER BY sortOrder ASC")
    fun observeByThread(threadId: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members")
    suspend fun listAll(): List<GroupMemberEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM group_members WHERE threadId = :threadId")
    suspend fun maxSortOrder(threadId: String): Int

    @Upsert
    suspend fun upsertAll(items: List<GroupMemberEntity>)

    @Query("DELETE FROM group_members WHERE threadId = :threadId AND friendId = :friendId")
    suspend fun delete(threadId: String, friendId: String)

    @Query("DELETE FROM group_members WHERE threadId = :threadId")
    suspend fun deleteByThread(threadId: String)

    @Query("DELETE FROM group_members WHERE friendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}
