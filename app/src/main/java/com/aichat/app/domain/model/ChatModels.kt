package com.aichat.app.domain.model

enum class ChatRole { SYSTEM, USER, ASSISTANT }

sealed interface ContentPart {
    data class Text(val text: String) : ContentPart
    data class Image(val mimeType: String, val base64: String) : ContentPart
}

/**
 * 发送给模型的单条消息。content 保留为内容块列表，以便 V1.0 接图片；多轮历史中的纯文本直接用 Text。
 */
data class ChatMessage(
    val role: ChatRole,
    val parts: List<ContentPart>,
) {
    val text: String get() = parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
    val hasImage: Boolean get() = parts.any { it is ContentPart.Image }

    companion object {
        fun text(role: ChatRole, content: String): ChatMessage = ChatMessage(role, listOf(ContentPart.Text(content)))
    }
}

data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    val stream: Boolean = true,
)

sealed interface StreamEvent {
    data class ContentDelta(val text: String) : StreamEvent
    data class ReasoningDelta(val text: String) : StreamEvent
    data class Usage(val promptTokens: Int, val completionTokens: Int) : StreamEvent
    data class Done(val finishReason: String?) : StreamEvent
    data class Failed(val code: Int?, val message: String) : StreamEvent
}

sealed interface LlmError {
    data class Http(val code: Int, val message: String) : LlmError
    data class Network(val message: String) : LlmError
    data object InvalidConfig : LlmError
    data class Unexpected(val message: String) : LlmError
}
