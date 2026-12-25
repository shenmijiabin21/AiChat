package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 收藏的消息：保存内容快照，即使原消息后来被删除或编辑也能查看。 */
@Entity(
    tableName = "favorites",
    indices = [Index(value = ["messageId"]), Index(value = ["threadId"])],
)
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val threadId: String,
    val senderType: String,
    val senderName: String?,
    val content: String,
    val note: String? = null,
    val createdAt: Long,
)
