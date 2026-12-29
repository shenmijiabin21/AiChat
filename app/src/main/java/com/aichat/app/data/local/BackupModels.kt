package com.aichat.app.data.local

import kotlinx.serialization.Serializable

/**
 * 备份文件格式（JSON）。故意不包含 API Key——密钥只存在 Keystore 加密的 DataStore 中，
 * 导出/导入后需要用户重新填写。schemaVersion 用于未来兼容迁移。
 * v2 增加：ModelConfig、Provider 明文授权、消息 requestId、记忆重要度、会话摘要模型、设置快照。
 * v5 增加：角色能力开关（FriendCapability）、消息互动卡片（MessageCard）与模板来源；
 * 卡片恢复只还原状态，不自动重放任何历史动作。
 * v6 增加：角色业务数据（心情日记、重要事件、学习主题/尝试、本地待办、提醒）；
 * 恢复只还原数据库记录，不重新排程提醒、不重放卡片动作、不触发模型请求。
 * v7 增加：好友扩展角色资料（RoleProfile），旧备份缺少该字段时按空白资料处理。
 * v8 增加：重要事件的发生时间、结果、跟进状态与追问时间；规划方案（PlanItem）。
 * v9 增加：好友 3D 模型绑定（FriendModelBinding）；ZIP 备份可选附带 role_models 文件。
 * v10 增加：3D 模型绑定上的内置人物单品穿搭键（outfit；没有模型引用的好友也可单独携带穿搭）。
 */
@Serializable
data class BackupFile(
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAt: Long,
    val friends: List<BackupFriend> = emptyList(),
    val threads: List<BackupThread> = emptyList(),
    val messages: List<BackupMessage> = emptyList(),
    val memories: List<BackupMemory> = emptyList(),
    val groupMembers: List<BackupGroupMember> = emptyList(),
    val providers: List<BackupProvider> = emptyList(),
    val modelConfigs: List<BackupModelConfig> = emptyList(),
    val settings: BackupSettings? = null,
    val favorites: List<BackupFavorite> = emptyList(),
    val attachments: List<BackupAttachment> = emptyList(),
    val friendCapabilities: List<BackupFriendCapability> = emptyList(),
    val messageCards: List<BackupMessageCard> = emptyList(),
    val moodEntries: List<BackupMoodEntry> = emptyList(),
    val importantEvents: List<BackupImportantEvent> = emptyList(),
    val studyTopics: List<BackupStudyTopic> = emptyList(),
    val studyAttempts: List<BackupStudyAttempt> = emptyList(),
    val todoItems: List<BackupTodoItem> = emptyList(),
    val reminders: List<BackupReminder> = emptyList(),
    val plans: List<BackupPlan> = emptyList(),
    val friendModels: List<BackupFriendModel> = emptyList(),
) {
    companion object {
        const val SCHEMA_VERSION = 10
    }
}

@Serializable
data class BackupFriendModel(
    val friendId: String,
    val modelRef: String? = null,
    val updatedAt: Long = 0,
    val outfit: String? = null,
)

@Serializable
data class BackupPlan(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val constraints: String = "",
    val content: String = "",
    val state: String = "DRAFT",
    val version: Int = 1,
    val changeNote: String? = null,
    val history: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sourceMessageId: String? = null,
)

@Serializable
data class BackupMoodEntry(
    val id: String,
    val ownerFriendId: String,
    val mood: String,
    val note: String? = null,
    val entryDate: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sourceMessageId: String? = null,
)

@Serializable
data class BackupImportantEvent(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val detail: String = "",
    val shareable: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sourceMessageId: String? = null,
    val occurredAt: Long? = null,
    val outcome: String? = null,
    val followUp: String = "pending",
    val askedAt: Long? = null,
)

@Serializable
data class BackupStudyTopic(
    val id: String,
    val ownerFriendId: String,
    val subject: String = "",
    val title: String,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class BackupStudyAttempt(
    val id: String,
    val ownerFriendId: String,
    val topicId: String? = null,
    val topicTitle: String = "",
    val questionType: String = "SINGLE",
    val question: String = "",
    val userAnswer: String = "",
    val correct: Boolean? = null,
    val correctAnswer: String = "",
    val explanation: String = "",
    val evaluationSource: String = "LOCAL",
    val createdAt: Long = 0,
    val sourceMessageId: String? = null,
)

@Serializable
data class BackupTodoItem(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val notes: String = "",
    val status: String = "ACTIVE",
    val priority: Int = 2,
    val dueAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val completedAt: Long? = null,
    val sourceMessageId: String? = null,
    val reminderId: String? = null,
)

@Serializable
data class BackupReminder(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val note: String = "",
    val remindAt: Long = 0,
    val timeZone: String = "",
    val status: String = "SCHEDULED",
    val scheduleState: String = "SCHEDULED",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val firedAt: Long? = null,
    val sourceMessageId: String? = null,
)

@Serializable
data class BackupFriendCapability(
    val friendId: String,
    val capabilityId: String,
    val enabled: Boolean = true,
    val configVersion: Int = 1,
    val configJson: String? = null,
    val updatedAt: Long = 0,
)

@Serializable
data class BackupMessageCard(
    val cardId: String,
    val messageId: String,
    val threadId: String,
    val ownerFriendId: String? = null,
    val type: String,
    val schemaVersion: Int = 1,
    val payloadJson: String,
    val state: String = "PENDING",
    val resultJson: String? = null,
    val businessRef: String? = null,
    val sourceActionId: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class BackupAttachment(
    val id: String,
    val messageId: String,
    val mimeType: String = "image/jpeg",
    val filePath: String,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    val status: String = "READY",
    val createdAt: Long = 0,
)

@Serializable
data class BackupFavorite(
    val id: String,
    val messageId: String,
    val threadId: String,
    val senderType: String,
    val senderName: String? = null,
    val content: String,
    val note: String? = null,
    val createdAt: Long = 0,
)

@Serializable
data class BackupSettings(
    val userName: String = "",
    val userAvatar: String = "",
    val chatBackground: String = "",
    val themeMode: String = "SYSTEM",
    val fontSizeScale: Float = 1f,
    val glassOpacity: Float = 0.6f,
    val glassBlur: Float = 14f,
)

@Serializable
data class BackupModelConfig(
    val providerId: String,
    val modelId: String,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsVision: Boolean? = null,
    val supportsReasoning: Boolean? = null,
    val supportsTools: Boolean? = null,
    val supportsStreaming: Boolean? = null,
    val updatedAt: Long = 0,
)

@Serializable
data class BackupGroupMember(
    val threadId: String,
    val friendId: String,
    val sortOrder: Int = 0,
)

@Serializable
data class BackupMemory(
    val id: String,
    val friendId: String,
    val content: String,
    val source: String = "MANUAL",
    val enabled: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val importance: Int = 3,
    val lastUsedAt: Long? = null,
    val useCount: Int = 0,
    val scope: String = "friend",
)

@Serializable
data class BackupFriend(
    val id: String,
    val name: String,
    val avatar: String = "🙂",
    val signature: String = "",
    val status: String = "online",
    val systemPrompt: String = "",
    val greeting: String = "",
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    val providerId: String? = null,
    val model: String? = null,
    val isBuiltin: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val callUser: String? = null,
    val callSelf: String? = null,
    val speakingStyle: String? = null,
    val replyLength: String? = null,
    val backgroundStory: String? = null,
    val ttsLanguage: String? = null,
    val ttsVoice: String? = null,
    val ttsRate: Float? = null,
    val autoRead: Boolean = false,
    val templateId: String? = null,
    val profile: com.aichat.app.domain.role.RoleProfile? = null,
)

@Serializable
data class BackupThread(
    val id: String,
    val type: String = "PRIVATE",
    val friendId: String? = null,
    val title: String? = null,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val summary: String? = null,
    val compressedUpToMessageId: String? = null,
    val createdAt: Long = 0,
    val summaryProviderId: String? = null,
    val summaryModel: String? = null,
    val kind: String = "PRIMARY",
    val parentThreadId: String? = null,
    val archived: Boolean = false,
    val shareMemories: Boolean = true,
    val draft: String? = null,
    val backgroundRef: String? = null,
    val accentColor: Int? = null,
    val updatedAt: Long = 0,
    val maxReplyPerRound: Int? = null,
    val includeHistoryImages: Boolean = false,
)

@Serializable
data class BackupMessage(
    val id: String,
    val threadId: String,
    val senderType: String,
    val senderFriendId: String? = null,
    val contentType: String = "TEXT",
    val content: String = "",
    val reasoningContent: String? = null,
    val status: String = "COMPLETE",
    val model: String? = null,
    val errorMessage: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val createdAt: Long = 0,
    val requestId: String? = null,
    val updatedAt: Long = 0,
    val replyGroupId: String? = null,
    val variantIndex: Int = 0,
    val activeVersion: Boolean = true,
    val quoteMessageId: String? = null,
)

@Serializable
data class BackupProvider(
    val id: String,
    val type: String,
    val name: String,
    val baseUrl: String,
    val modelIds: List<String> = emptyList(),
    val defaultModel: String? = null,
    val isEnabled: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val allowCleartext: Boolean = false,
)

sealed interface BackupResult {
    data class Success(val stats: BackupStats) : BackupResult
    data class Failure(val message: String) : BackupResult
}

data class BackupStats(
    val friends: Int = 0,
    val threads: Int = 0,
    val messages: Int = 0,
    val providers: Int = 0,
    val memories: Int = 0,
    val modelConfigs: Int = 0,
    val attachments: Int = 0,
    val cards: Int = 0,
    val capabilities: Int = 0,
    val moods: Int = 0,
    val events: Int = 0,
    val plans: Int = 0,
    val studyTopics: Int = 0,
    val studyAttempts: Int = 0,
    val todos: Int = 0,
    val reminders: Int = 0,
    val mediaFiles: Int = 0,
    val models: Int = 0,
    val skippedStaleStreaming: Int = 0,
    val overwritten: Int = 0,
    val warnings: List<String> = emptyList(),
)
