package com.aichat.app.domain.model

enum class MessageSender {
    USER, FRIEND, SYSTEM;

    companion object {
        fun fromName(value: String): MessageSender =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

enum class MessageStatus {
    /** 请求已创建、尚未收到任何内容或正在接收。 */
    STREAMING,
    /** 正常完成。 */
    COMPLETE,
    /** 用户主动停止，保留已生成的部分内容。 */
    STOPPED,
    /** 请求失败（网络、鉴权、限流、模型错误等）。 */
    ERROR,
    /** 进程/页面被终止时遗留的未完成回复，启动时标记，允许手动重试。 */
    INTERRUPTED;

    companion object {
        fun fromName(value: String): MessageStatus =
            entries.firstOrNull { it.name == value } ?: ERROR
    }
}

/** 可进入后续对话上下文的消息状态：ERROR/INTERRUPTED 排除，STOPPED 默认排除（可由用户显式继续）。 */
fun MessageStatus.isUsableForContext(includeStopped: Boolean = false): Boolean =
    this == MessageStatus.COMPLETE || (includeStopped && this == MessageStatus.STOPPED)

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
    /** 可视化人设：留空时退回 systemPrompt。 */
    val callUser: String? = null,
    val callSelf: String? = null,
    val speakingStyle: String? = null,
    val replyLength: String? = null,
    val backgroundStory: String? = null,
    /** 角色专属声音配置：语言标签、音色、语速、是否自动朗读。 */
    val ttsLanguage: String? = null,
    val ttsVoice: String? = null,
    val ttsRate: Float? = null,
    val autoRead: Boolean = false,
    /** 创建时所用的角色模板 id（如 companion/tutor/steward）；仅用于显示来源。 */
    val templateId: String? = null,
    /** 角色扩展资料（v0.7.0 P5）：默认空白，全部可留空。 */
    val profile: com.aichat.app.domain.role.RoleProfile = com.aichat.app.domain.role.RoleProfile(),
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
    val summaryProviderId: String? = null,
    val summaryModel: String? = null,
    val kind: String = ThreadKind.PRIMARY,
    val parentThreadId: String? = null,
    val archived: Boolean = false,
    val shareMemories: Boolean = true,
    val draft: String? = null,
    val backgroundRef: String? = null,
    val accentColor: Int? = null,
    val updatedAt: Long = createdAt,
    /** 群聊本轮最多回复人数（模型调用预算）；null 使用默认值。 */
    val maxReplyPerRound: Int? = null,
    /** 是否把历史消息中的图片附带给模型；默认 false。 */
    val includeHistoryImages: Boolean = false,
) {
    val isTopic: Boolean get() = kind == ThreadKind.TOPIC
    val isGroup: Boolean get() = type == ThreadType.GROUP
}

object ThreadKind {
    const val PRIMARY = "PRIMARY"
    const val TOPIC = "TOPIC"
    const val GROUP = "GROUP"
}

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
    val requestId: String? = null,
    val updatedAt: Long = createdAt,
    /** 同一 replyGroupId 下互为版本（编辑旧消息/重新生成产生新变体）。 */
    val replyGroupId: String? = null,
    val variantIndex: Int = 0,
    val activeVersion: Boolean = true,
    val quoteMessageId: String? = null,
    /** 图片附件（按时间顺序）；纯文本消息为空。 */
    val attachments: List<MessageAttachment> = emptyList(),
    /** 消息下方挂载的结构化互动卡片（已校验、随消息版本持久化）。 */
    val cards: List<com.aichat.app.domain.card.MessageCard> = emptyList(),
) {
    val isUser: Boolean get() = senderType == MessageSender.USER
    val hasAttachments: Boolean get() = attachments.isNotEmpty()
}

object ThreadType {
    const val PRIVATE = "PRIVATE"
    const val GROUP = "GROUP"
}
