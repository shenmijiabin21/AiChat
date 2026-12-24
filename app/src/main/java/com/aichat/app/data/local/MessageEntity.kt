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
)
