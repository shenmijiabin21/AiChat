package com.aichat.app.domain.model

enum class MessageSender {
    USER, FRIEND, SYSTEM;

    companion object {
        fun fromName(value: String): MessageSender =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

enum class MessageStatus {
    STREAMING, COMPLETE, STOPPED, ERROR;

    companion object {
        fun fromName(value: String): MessageStatus =
            entries.firstOrNull { it.name == value } ?: ERROR
    }
}

data class Friend(
    val id: String,
    val name: String,
    val avatar: String,
    val signature: String,
    val status: String,
    val systemPrompt: String,
    val greeting: String,
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    val providerId: String? = null,
    val model: String? = null,
    val isBuiltin: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

data class ChatThread(
    val id: String,
    val type: String,
    val friendId: String?,
    val title: String?,
    val lastMessagePreview: String?,
    val lastMessageAt: Long,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val unreadCount: Int = 0,
    val summary: String? = null,
    val compressedUpToMessageId: String? = null,
    val createdAt: Long,
)

data class Message(
    val id: String,
    val threadId: String,
    val senderType: MessageSender,
    val senderFriendId: String?,
    val contentType: String = "TEXT",
    val content: String,
    val attachmentsJson: String? = null,
    val reasoningContent: String? = null,
    val status: MessageStatus = MessageStatus.COMPLETE,
    val model: String? = null,
    val errorMessage: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val createdAt: Long,
)

object ThreadType {
    const val PRIVATE = "PRIVATE"
    const val GROUP = "GROUP"
}
