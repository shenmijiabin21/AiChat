package com.aichat.app.data.local

import kotlinx.serialization.Serializable

/**
 * 备份文件格式（JSON）。故意不包含 API Key——密钥只存在 Keystore 加密的 DataStore 中，
 * 导出/导入后需要用户重新填写。schemaVersion 用于未来兼容迁移。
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
) {
    companion object {
        const val SCHEMA_VERSION = 1
    }
}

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
)
