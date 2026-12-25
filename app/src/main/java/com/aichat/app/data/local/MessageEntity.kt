package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [Index(value = ["threadId"])],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val threadId: String,
    val senderType: String,
    val senderFriendId: String?,
    val contentType: String = "TEXT",
    val content: String,
    val attachmentsJson: String? = null,
    val reasoningContent: String? = null,
    val status: String,
    val model: String? = null,
    val errorMessage: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val createdAt: Long,
    /** 触发这条回复的请求 id；终态写入时用它与状态做一次「只成功收尾一次」的原子更新。 */
    val requestId: String? = null,
    val updatedAt: Long = createdAt,
)
