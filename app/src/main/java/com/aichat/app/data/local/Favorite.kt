package com.aichat.app.data.local

data class Favorite(
    val id: String,
    val messageId: String,
    val threadId: String,
    val senderType: String,
    val senderName: String?,
    val content: String,
    val note: String?,
    val createdAt: Long,
)
