package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "memories",
    indices = [Index(value = ["friendId"])],
)
data class MemoryEntity(
    @PrimaryKey val id: String,
    val friendId: String,
    val content: String,
    val source: String,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
)
