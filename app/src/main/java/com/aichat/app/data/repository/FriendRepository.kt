package com.aichat.app.data.repository

import com.aichat.app.data.local.BuiltinFriends
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.role.RoleCapabilityPolicy
import com.aichat.app.domain.role.RoleCapabilityRegistry
import com.aichat.app.domain.role.RoleProfile
import com.aichat.app.domain.role.RoleProfileCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FriendRepository @Inject constructor(
    private val friendDao: FriendDao,
    private val threadDao: ThreadDao,
    private val messageDao: MessageDao,
    private val memoryDao: com.aichat.app.data.local.MemoryDao,
    private val avatarStore: com.aichat.app.data.avatar.AvatarStore,
    private val groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
    private val tx: com.aichat.app.data.local.TransactionRunner = com.aichat.app.data.local.DirectTransactionRunner,
    private val settingsStore: com.aichat.app.data.datastore.SettingsStore? = null,
    private val capabilityRepository: RoleCapabilityRepository? = null,
    private val capabilityDao: com.aichat.app.data.local.FriendCapabilityDao = com.aichat.app.data.local.FriendCapabilityDaoStub,
    private val messageCardDao: com.aichat.app.data.local.MessageCardDao = com.aichat.app.data.local.MessageCardDaoStub,
    private val cardActionReceiptDao: com.aichat.app.data.local.CardActionReceiptDao = com.aichat.app.data.local.CardActionReceiptDaoStub,
    private val moodEntryDao: com.aichat.app.data.local.MoodEntryDao = com.aichat.app.data.local.RoleDataDaoStubs.moodEntryDao(),
    private val importantEventDao: com.aichat.app.data.local.ImportantEventDao = com.aichat.app.data.local.RoleDataDaoStubs.importantEventDao(),
    private val studyDao: com.aichat.app.data.local.StudyDao = com.aichat.app.data.local.RoleDataDaoStubs.studyDao(),
    private val todoDao: com.aichat.app.data.local.TodoDao = com.aichat.app.data.local.RoleDataDaoStubs.todoDao(),
    private val reminderDao: com.aichat.app.data.local.ReminderDao = com.aichat.app.data.local.RoleDataDaoStubs.reminderDao(),
    private val planItemDao: com.aichat.app.data.local.PlanItemDao = com.aichat.app.data.local.RoleDataDaoStubs.planItemDao(),
    private val friendModelDao: com.aichat.app.data.local.FriendModelDao = com.aichat.app.data.local.FriendModelDaoStub,
    private val roleModelStore: com.aichat.app.data.rolemodel.RoleModelFileStore? = null,
) {
    val friends: Flow<List<Friend>> = friendDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun get(id: String): Friend? = friendDao.findById(id)?.toDomain()

    /** 首次启动时灌入内置预设好友，并为他们创建私聊线程与开场白消息。 */
    suspend fun seedBuiltinIfEmpty() {
        if (friendDao.count() > 0) return
        BuiltinFriends.presets.forEach { preset ->
            val now = System.currentTimeMillis()
            val friend = FriendEntity(
                id = preset.id,
                name = preset.name,
                avatar = preset.avatar,
                signature = preset.signature,
                status = "online",
                systemPrompt = preset.systemPrompt,
                greeting = preset.greeting,
                temperature = preset.temperature,
                isBuiltin = true,
                createdAt = now,
                updatedAt = now,
            )
            friendDao.upsert(friend)
            // 既有内置好友保持旧版默认能力（聊天 + 长期记忆），不自动开启新能力。
            capabilityRepository?.ensureConfigured(friend.id, RoleCapabilityPolicy.legacyEnabled())
            val threadId = ensurePrivateThread(friend)
            if (preset.greeting.isNotBlank()) {
                messageDao.upsert(
                    com.aichat.app.data.local.MessageEntity(
                        id = UUID.randomUUID().toString(),
                        threadId = threadId,
                        senderType = MessageSender.FRIEND.name,
                        senderFriendId = friend.id,
                        content = preset.greeting,
                        status = MessageStatus.COMPLETE.name,
                        createdAt = now,
                    )
                )
                threadDao.updateLastMessage(threadId, preset.greeting, now, incrementUnread = false)
            }
        }
    }

    suspend fun save(
        id: String?,
        name: String,
        avatar: String,
        signature: String,
        systemPrompt: String,
        greeting: String,
        temperature: Float?,
        topP: Float?,
        maxTokens: Int?,
        providerId: String?,
        model: String?,
        callUser: String? = null,
        callSelf: String? = null,
        speakingStyle: String? = null,
        replyLength: String? = null,
        backgroundStory: String? = null,
        ttsLanguage: String? = null,
        ttsVoice: String? = null,
        ttsRate: Float? = null,
        autoRead: Boolean = false,
        /** 新建好友时使用的角色模板 id；只用于决定新好友的初始能力与来源，不影响已有好友。 */
        templateId: String? = null,
        /** 角色扩展资料（P5）；留空时保留旧值，旧好友行为不变。 */
        profile: RoleProfile? = null,
    ): Friend {
        val existing = id?.let { friendDao.findById(it) }
        val now = System.currentTimeMillis()
        val entity = FriendEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            avatar = avatar.trim().ifBlank { "🙂" },
            signature = signature.trim(),
            status = existing?.status ?: "online",
            systemPrompt = systemPrompt.trim(),
            greeting = greeting.trim(),
            temperature = temperature,
            topP = topP,
            maxTokens = maxTokens,
            providerId = providerId?.takeIf { it.isNotBlank() },
            model = model?.takeIf { it.isNotBlank() },
            isBuiltin = existing?.isBuiltin ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            callUser = callUser?.trim()?.takeIf { it.isNotBlank() },
            callSelf = callSelf?.trim()?.takeIf { it.isNotBlank() },
            speakingStyle = speakingStyle?.trim()?.takeIf { it.isNotBlank() },
            replyLength = replyLength?.trim()?.takeIf { it.isNotBlank() },
            backgroundStory = backgroundStory?.trim()?.takeIf { it.isNotBlank() },
            ttsLanguage = ttsLanguage?.trim()?.takeIf { it.isNotBlank() },
            ttsVoice = ttsVoice?.trim()?.takeIf { it.isNotBlank() },
            ttsRate = ttsRate?.takeIf { it > 0f },
            autoRead = autoRead,
            templateId = templateId?.trim()?.takeIf { it.isNotBlank() } ?: existing?.templateId,
            // 显式传入空白资料（用户清空了所有扩展字段）时保存为 null；未传入（profile == null）时保留旧值。
            profileJson = when {
                profile != null -> profile.takeUnless { it.isBlank }?.let { RoleProfileCodec.encode(it) }
                else -> existing?.profileJson
            },
        )
        friendDao.upsert(entity)
        if (existing == null) {
            // 新建好友按模板给出初始能力；未指定模板时保持旧版默认（聊天 + 长期记忆）。
            val initial = RoleCapabilityRegistry.defaultEnabledForTemplate(templateId)
            capabilityRepository?.ensureConfigured(entity.id, initial)
        }
        val threadId = ensurePrivateThread(entity)
        if (existing == null && greeting.isNotBlank()) {
            messageDao.upsert(
                com.aichat.app.data.local.MessageEntity(
                    id = UUID.randomUUID().toString(),
                    threadId = threadId,
                    senderType = MessageSender.FRIEND.name,
                    senderFriendId = entity.id,
                    content = greeting.trim(),
                    status = MessageStatus.COMPLETE.name,
                    createdAt = now,
                )
            )
            threadDao.updateLastMessage(threadId, greeting.trim(), now, incrementUnread = false)
        }
        return entity.toDomain()
    }

    /**
     * 克隆好友：复制全部人设/模型参数/开场白/可视化字段，生成新的好友 id 与私聊线程；
     * 不复制聊天记录与记忆（用户可随后自行决定）。
     */
    suspend fun clone(sourceId: String, newName: String? = null): Friend? {
        val source = friendDao.findById(sourceId) ?: return null
        val now = System.currentTimeMillis()
        val entity = source.copy(
            id = UUID.randomUUID().toString(),
            name = newName?.trim()?.takeIf { it.isNotBlank() } ?: "${source.name} 副本",
            isBuiltin = false,
            createdAt = now,
            updatedAt = now,
        )
        val sourceCapabilities = capabilityRepository?.enabledFor(sourceId)
        val saved = save(entity = entity)
        // 克隆复制来源好友当前启用的能力组合（不复制其聊天记录与记忆）。
        if (sourceCapabilities != null) {
            capabilityRepository?.save(saved.id, sourceCapabilities)
        }
        // 3D 模型绑定一并复制：共用同一模型文件，删除任一方时按引用计数保留。
        runCatching {
            friendModelDao.findById(sourceId)?.let { binding ->
                if (com.aichat.app.data.rolemodel.RoleModelRefs.isRef(binding.modelRef)) {
                    friendModelDao.upsert(binding.copy(friendId = saved.id, updatedAt = now))
                }
            }
        }
        return saved
    }

    private suspend fun save(entity: FriendEntity): Friend {
        friendDao.upsert(entity)
        val threadId = ensurePrivateThread(entity)
        if (entity.greeting.isNotBlank()) {
            messageDao.upsert(
                com.aichat.app.data.local.MessageEntity(
                    id = UUID.randomUUID().toString(),
                    threadId = threadId,
                    senderType = MessageSender.FRIEND.name,
                    senderFriendId = entity.id,
                    content = entity.greeting,
                    status = MessageStatus.COMPLETE.name,
                    createdAt = System.currentTimeMillis(),
                )
            )
        }
        return entity.toDomain()
    }

    /**
     * 导出单个好友配置为 JSON（不含 API Key 与私密聊天/记忆，含能力开关与模板来源）。
     */
    suspend fun exportConfig(id: String): String? {
        val friend = friendDao.findById(id) ?: return null
        val enabled = capabilityRepository?.enabledFor(id)
        val dto = FriendConfigExport.fromEntity(friend).copy(
            capabilities = enabled?.toList()?.sorted(),
            roleModelRef = friendModelDao.findById(id)?.modelRef?.takeIf {
                com.aichat.app.data.rolemodel.RoleModelRefs.isRef(it)
            },
        )
        return FriendConfigCodec.encode(dto)
    }

    /**
     * 导入好友配置：总是创建新好友（不改动已有好友），返回导入后的 Friend；解析失败返回 null。
     * 配置包只含能力开关，不含心情/学习/待办等私密业务数据。
     */
    suspend fun importConfig(raw: String): Friend? {
        val dto = FriendConfigCodec.decode(raw) ?: return null
        val now = System.currentTimeMillis()
        val entity = FriendEntity(
            id = UUID.randomUUID().toString(),
            name = dto.name.trim().ifBlank { "导入的好友" },
            avatar = dto.avatar.trim().ifBlank { "🙂" },
            signature = dto.signature,
            status = dto.status.ifBlank { "online" },
            systemPrompt = dto.systemPrompt,
            greeting = dto.greeting,
            temperature = dto.temperature,
            topP = dto.topP,
            maxTokens = dto.maxTokens,
            providerId = null,
            model = dto.model,
            isBuiltin = false,
            createdAt = now,
            updatedAt = now,
            callUser = dto.callUser,
            callSelf = dto.callSelf,
            speakingStyle = dto.speakingStyle,
            replyLength = dto.replyLength,
            backgroundStory = dto.backgroundStory,
            ttsLanguage = dto.ttsLanguage,
            ttsVoice = dto.ttsVoice,
            ttsRate = dto.ttsRate,
            autoRead = dto.autoRead,
            templateId = dto.templateId,
            profileJson = dto.profile?.takeUnless { it.isBlank }?.let { RoleProfileCodec.encode(it) },
        )
        val saved = save(entity)
        // 3D 形象引用只在当前设备已有同引用的合法文件时沿用，否则保持内置（导入素材不随配置包分发）。
        val ref = dto.roleModelRef
        if (com.aichat.app.data.rolemodel.RoleModelRefs.isRef(ref) && roleModelStore?.exists(ref) == true) {
            friendModelDao.upsert(
                com.aichat.app.data.local.FriendModelEntity(
                    friendId = saved.id, modelRef = ref, updatedAt = now,
                )
            )
        }
        if (dto.capabilities != null) {
            capabilityRepository?.save(saved.id, dto.capabilities.toSet())
        } else if (dto.templateId != null) {
            capabilityRepository?.save(saved.id, RoleCapabilityRegistry.defaultEnabledForTemplate(dto.templateId))
        }
        return saved
    }

    /** 确保好友存在一个私聊线程，返回线程 id。 */
    suspend fun ensurePrivateThread(friend: FriendEntity): String {
        threadDao.findPrivateByFriend(friend.id)?.let { return it.id }
        val thread = ThreadEntity(
            id = UUID.randomUUID().toString(),
            type = "PRIVATE",
            friendId = friend.id,
            title = friend.name,
            lastMessagePreview = null,
            lastMessageAt = System.currentTimeMillis(),
            createdAt = System.currentTimeMillis(),
        )
        threadDao.upsert(thread)
        return thread.id
    }

    /**
     * 删除好友：私聊线程与消息、记忆、群成员关系、好友本身在同一事务内删除；
     * 头像图片文件在事务成功后清理，且仅当没有其他好友或用户头像仍引用同一文件时才删除，
     * 避免误删共同资源。
     */
    suspend fun delete(id: String) {
        val friend = friendDao.findById(id) ?: return
        val sharedAvatar = friend.avatar
        val sharedModelRef = friendModelDao.findById(friend.id)?.modelRef?.takeIf {
            com.aichat.app.data.rolemodel.RoleModelRefs.isRef(it)
        }
        tx.run {
            // 同一好友若存在多条私聊线程（历史数据），一并清理，避免孤儿消息。
            threadDao.listAll().filter { it.friendId == friend.id && it.type == "PRIVATE" }.forEach { thread ->
                cardActionReceiptDao.deleteByThread(thread.id)
                messageCardDao.deleteByThread(thread.id)
                messageDao.deleteByThread(thread.id)
                threadDao.delete(thread.id)
            }
            memoryDao.deleteByFriend(friend.id)
            capabilityDao.deleteByFriend(friend.id)
            // 角色业务数据随角色本身一起删除（用户确认删除好友即确认清理其私密记录）。
            moodEntryDao.deleteByFriend(friend.id)
            importantEventDao.deleteByFriend(friend.id)
            studyDao.deleteAttemptsByFriend(friend.id)
            studyDao.deleteTopicsByFriend(friend.id)
            todoDao.deleteByFriend(friend.id)
            reminderDao.deleteByFriend(friend.id)
            planItemDao.deleteByFriend(friend.id)
            // 从所有群聊中移除该好友，避免群里残留已删除的成员。
            groupMemberDao.deleteByFriend(friend.id)
            friendModelDao.delete(friend.id)
            friendDao.delete(friend.id)
        }
        val stillReferenced = friendDao.listAll().any { it.avatar == sharedAvatar } ||
            runCatching { settingsStore?.settingsSnapshot()?.userAvatar == sharedAvatar }.getOrDefault(false)
        if (!stillReferenced) avatarStore.delete(sharedAvatar)
        val modelRef = sharedModelRef
        if (modelRef != null) {
            val stillUsed = friendModelDao.listAll().any { it.modelRef == modelRef }
            if (!stillUsed) roleModelStore?.delete(modelRef)
        }
    }
}
