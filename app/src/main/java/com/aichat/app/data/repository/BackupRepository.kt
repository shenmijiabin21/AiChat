package com.aichat.app.data.repository

import com.aichat.app.data.local.BackupFile
import com.aichat.app.data.local.BackupFriend
import com.aichat.app.data.local.BackupMemory
import com.aichat.app.data.local.BackupMessage
import com.aichat.app.data.local.BackupProvider
import com.aichat.app.data.local.BackupResult
import com.aichat.app.data.local.BackupStats
import com.aichat.app.data.local.BackupThread
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.data.local.ProviderDao
import com.aichat.app.data.local.ProviderEntity
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 数据导入导出：纯 JSON 文件，不需要存储权限（由调用方通过 SAF 写入/读取）。
 * 导出不含 API Key；导入采用 upsert 合并，不会删除本地已有数据。
 */
@Singleton
class BackupRepository @Inject constructor(
    private val friendDao: FriendDao,
    private val threadDao: ThreadDao,
    private val messageDao: MessageDao,
    private val providerDao: ProviderDao,
    private val memoryDao: MemoryDao,
    private val groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
    private val avatarChecker: com.aichat.app.data.avatar.AvatarFileChecker = com.aichat.app.data.avatar.AvatarFileChecker { false },
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun exportJson(): String {
        val friends = friendDao.listAll().map {
            BackupFriend(
                id = it.id, name = it.name, avatar = it.avatar, signature = it.signature,
                status = it.status, systemPrompt = it.systemPrompt, greeting = it.greeting,
                temperature = it.temperature, topP = it.topP, maxTokens = it.maxTokens,
                providerId = it.providerId, model = it.model, isBuiltin = it.isBuiltin,
                createdAt = it.createdAt, updatedAt = it.updatedAt,
            )
        }
        val threads = threadDao.listAll().map {
            BackupThread(
                id = it.id, type = it.type, friendId = it.friendId, title = it.title,
                pinned = it.pinned, muted = it.muted, summary = it.summary,
                compressedUpToMessageId = it.compressedUpToMessageId, createdAt = it.createdAt,
            )
        }
        val messages = messageDao.listAll().map {
            BackupMessage(
                id = it.id, threadId = it.threadId, senderType = it.senderType,
                senderFriendId = it.senderFriendId, contentType = it.contentType, content = it.content,
                reasoningContent = it.reasoningContent, status = it.status, model = it.model,
                errorMessage = it.errorMessage, promptTokens = it.promptTokens,
                completionTokens = it.completionTokens, createdAt = it.createdAt,
            )
        }
        val providers = providerDao.listAll().map {
            BackupProvider(
                id = it.id, type = it.type, name = it.name, baseUrl = it.baseUrl,
                modelIds = it.modelIds, defaultModel = it.defaultModel, isEnabled = it.isEnabled,
                createdAt = it.createdAt, updatedAt = it.updatedAt,
            )
        }
        val memories = memoryDao.listAll().map {
            BackupMemory(
                id = it.id, friendId = it.friendId, content = it.content, source = it.source,
                enabled = it.enabled, createdAt = it.createdAt, updatedAt = it.updatedAt,
            )
        }
        val groupMembers = groupMemberDao.listAll().map {
            com.aichat.app.data.local.BackupGroupMember(
                threadId = it.threadId, friendId = it.friendId, sortOrder = it.sortOrder,
            )
        }
        val file = BackupFile(
            exportedAt = System.currentTimeMillis(),
            friends = friends,
            threads = threads,
            messages = messages,
            memories = memories,
            groupMembers = groupMembers,
            providers = providers,
        )
        return json.encodeToString(file)
    }

    suspend fun importJson(raw: String): BackupResult {
        val file = try {
            json.decodeFromString<BackupFile>(raw)
        } catch (e: Exception) {
            return BackupResult.Failure("备份文件格式无法解析：${e.message ?: "未知错误"}")
        }
        if (file.schemaVersion > BackupFile.SCHEMA_VERSION) {
            return BackupResult.Failure("备份版本过新（v${file.schemaVersion}），请升级应用后再导入")
        }
        return runCatching {
            file.friends.forEach { f ->
                // 图片头像是设备本地文件，换设备导入后文件不存在时回退为默认 emoji，避免指向失效路径。
                val avatar = if (com.aichat.app.data.avatar.AvatarRefs.isImageRef(f.avatar) && !avatarChecker.exists(f.avatar)) {
                    "🙂"
                } else {
                    f.avatar
                }
                friendDao.upsert(
                    FriendEntity(
                        id = f.id, name = f.name, avatar = avatar, signature = f.signature,
                        status = f.status, systemPrompt = f.systemPrompt, greeting = f.greeting,
                        temperature = f.temperature, topP = f.topP, maxTokens = f.maxTokens,
                        providerId = f.providerId, model = f.model, isBuiltin = f.isBuiltin,
                        createdAt = f.createdAt, updatedAt = f.updatedAt,
                    )
                )
            }
            file.threads.forEach { t ->
                val lastMessage = file.messages.filter { it.threadId == t.id }.maxByOrNull { it.createdAt }
                threadDao.upsert(
                    ThreadEntity(
                        id = t.id, type = t.type, friendId = t.friendId, title = t.title,
                        lastMessagePreview = lastMessage?.content?.take(60),
                        lastMessageAt = lastMessage?.createdAt ?: t.createdAt,
                        pinned = t.pinned, muted = t.muted, unreadCount = 0,
                        summary = t.summary, compressedUpToMessageId = t.compressedUpToMessageId,
                        createdAt = t.createdAt,
                    )
                )
            }
            file.messages.forEach { m ->
                messageDao.upsert(
                    MessageEntity(
                        id = m.id, threadId = m.threadId, senderType = m.senderType,
                        senderFriendId = m.senderFriendId, contentType = m.contentType,
                        content = m.content, reasoningContent = m.reasoningContent,
                        status = m.status, model = m.model, errorMessage = m.errorMessage,
                        promptTokens = m.promptTokens, completionTokens = m.completionTokens,
                        createdAt = m.createdAt,
                    )
                )
            }
            file.providers.forEach { p ->
                providerDao.upsert(
                    ProviderEntity(
                        id = p.id, type = p.type, name = p.name, baseUrl = p.baseUrl,
                        modelIds = p.modelIds, defaultModel = p.defaultModel, isEnabled = p.isEnabled,
                        createdAt = p.createdAt, updatedAt = p.updatedAt,
                    )
                )
            }
            file.memories.forEach { m ->
                memoryDao.upsert(
                    MemoryEntity(
                        id = m.id, friendId = m.friendId, content = m.content, source = m.source,
                        enabled = m.enabled, createdAt = m.createdAt, updatedAt = m.updatedAt,
                    )
                )
            }
            if (file.groupMembers.isNotEmpty()) {
                groupMemberDao.upsertAll(
                    file.groupMembers.map {
                        com.aichat.app.data.local.GroupMemberEntity(it.threadId, it.friendId, it.sortOrder)
                    }
                )
            }
            BackupResult.Success(
                BackupStats(
                    friends = file.friends.size,
                    threads = file.threads.size,
                    messages = file.messages.size,
                    providers = file.providers.size,
                    memories = file.memories.size,
                )
            )
        }.getOrElse { BackupResult.Failure("导入失败：${it.message ?: "未知错误"}") }
    }
}
