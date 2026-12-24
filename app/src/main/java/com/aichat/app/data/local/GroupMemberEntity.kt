package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "group_members",
    primaryKeys = ["threadId", "friendId"],
    indices = [Index(value = ["friendId"])],
)
data class GroupMemberEntity(
    val threadId: String,
    val friendId: String,
    val sortOrder: Int = 0,
)
