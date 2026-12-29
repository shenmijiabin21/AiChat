package com.aichat.app.data.repository

import com.aichat.app.data.avatar.AvatarFileChecker
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.background.BackgroundRefs
import com.aichat.app.data.datastore.SettingsStore
import com.aichat.app.data.local.BackupFile
import com.aichat.app.data.local.BackupFriend
import com.aichat.app.data.local.BackupMemory
import com.aichat.app.data.local.BackupMessage
import com.aichat.app.data.local.BackupModelConfig
import com.aichat.app.data.local.BackupProvider
import com.aichat.app.data.local.BackupResult
import com.aichat.app.data.local.BackupSettings
import com.aichat.app.data.local.BackupStats
import com.aichat.app.data.local.BackupThread
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.data.local.ModelConfigDao
import com.aichat.app.data.local.ModelConfigEntity
import com.aichat.app.data.local.ProviderDao
import com.aichat.app.data.local.ProviderEntity
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import com.aichat.app.data.local.TransactionRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 数据导入导出：
 * - JSON：纯数据备份（兼容旧版 v1），不含 API Key；
 * - ZIP：版本化备份包（manifest.json + data.json + media/avatars/... + media/backgrounds/...），
 *   默认包含头像与聊天背景媒体文件，换设备恢复后不依赖原文件。
 * 导入采用 upsert 合并；整个导入在单个 Room 事务内执行，任何异常都会回滚，媒体文件同步清理。
 */
@Singleton
class BackupRepository @Inject constructor(
    private val friendDao: FriendDao,
    private val threadDao: ThreadDao,
    private val messageDao: MessageDao,
    private val providerDao: ProviderDao,
    private val memoryDao: MemoryDao,
    private val groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
    private val modelConfigDao: ModelConfigDao,
    private val favoriteDao: com.aichat.app.data.local.FavoriteDao,
    private val tx: TransactionRunner,
    private val settingsStore: SettingsStore? = null,
    private val mediaStore: BackupMediaStore? = null,
    private val avatarChecker: AvatarFileChecker = AvatarFileChecker { false },
    private val attachmentDao: com.aichat.app.data.local.AttachmentDao = com.aichat.app.data.local.AttachmentDaoStub,
    private val attachmentChecker: com.aichat.app.data.attachment.AttachmentFileChecker =
        com.aichat.app.data.attachment.AttachmentFileChecker { false },
    private val capabilityDao: com.aichat.app.data.local.FriendCapabilityDao = com.aichat.app.data.local.FriendCapabilityDaoStub,
    private val cardDao: com.aichat.app.data.local.MessageCardDao = com.aichat.app.data.local.MessageCardDaoStub,
    private val receiptDao: com.aichat.app.data.local.CardActionReceiptDao = com.aichat.app.data.local.CardActionReceiptDaoStub,
    private val moodEntryDao: com.aichat.app.data.local.MoodEntryDao = com.aichat.app.data.local.RoleDataDaoStubs.moodEntryDao(),
    private val importantEventDao: com.aichat.app.data.local.ImportantEventDao = com.aichat.app.data.local.RoleDataDaoStubs.importantEventDao(),
    private val studyDao: com.aichat.app.data.local.StudyDao = com.aichat.app.data.local.RoleDataDaoStubs.studyDao(),
    private val todoDao: com.aichat.app.data.local.TodoDao = com.aichat.app.data.local.RoleDataDaoStubs.todoDao(),
    private val reminderDao: com.aichat.app.data.local.ReminderDao = com.aichat.app.data.local.RoleDataDaoStubs.reminderDao(),
    private val planItemDao: com.aichat.app.data.local.PlanItemDao = com.aichat.app.data.local.RoleDataDaoStubs.planItemDao(),
    private val friendModelDao: com.aichat.app.data.local.FriendModelDao = com.aichat.app.data.local.FriendModelDaoStub,
    private val roleModelStore: com.aichat.app.data.rolemodel.RoleModelFileStore? = null,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun exportJson(): String = json.encodeToString(buildBackupFile())

    /** 导出 ZIP 备份包：包含数据 JSON 与（可选）头像/背景媒体文件；媒体文件缺失时跳过。 */
    suspend fun exportZip(includeMedia: Boolean = true): ByteArray = withContext(Dispatchers.IO) {
        val file = buildBackupFile()
        val mediaPaths = collectMediaPaths(file, includeMedia)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(
                compactJson.encodeToString(
                    BackupManifest(file.schemaVersion, System.currentTimeMillis(), mediaPaths)
                ).toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(compactJson.encodeToString(file).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            mediaPaths.forEach { path ->
                val bytes = mediaStore?.read(path) ?: return@forEach
                zip.putNextEntry(ZipEntry(MEDIA_PREFIX + path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        out.toByteArray()
    }

    /** 兼容入口：自动识别 JSON 或 ZIP 字节并导入。 */
    suspend fun importBytes(bytes: ByteArray): BackupResult {
        if (isZip(bytes)) return importZipBytes(bytes)
        return importJson(bytes.toString(Charsets.UTF_8))
    }

    suspend fun importJson(raw: String): BackupResult {
        val file = try {
            compactJson.decodeFromString<BackupFile>(raw)
        } catch (e: Exception) {
            return BackupResult.Failure("备份文件格式无法解析：${e.message ?: "未知错误"}")
        }
        return when (val v = BackupValidator.validate(file, raw.length)) {
            is BackupValidation.Invalid -> BackupResult.Failure(v.message)
            is BackupValidation.Valid -> applyImport(v.file, media = emptyMap(), warnings = v.warnings)
        }
    }

    suspend fun importZipBytes(bytes: ByteArray): BackupResult = withContext(Dispatchers.IO) {
        val entries = try {
            readZip(bytes)
        } catch (e: Exception) {
            return@withContext BackupResult.Failure("ZIP 备份无法读取：${e.message ?: "文件损坏"}")
        }
        val manifest = entries[MANIFEST_ENTRY]?.let {
            runCatching { compactJson.decodeFromString<BackupManifest>(it.toString(Charsets.UTF_8)) }.getOrNull()
        }
        if (manifest != null && manifest.schemaVersion > BackupFile.SCHEMA_VERSION) {
            return@withContext BackupResult.Failure("备份版本过新（v${manifest.schemaVersion}），请升级应用后再导入")
        }
        val dataBytes = entries[DATA_ENTRY] ?: return@withContext BackupResult.Failure("ZIP 备份缺少 data.json")
        val file = try {
            compactJson.decodeFromString<BackupFile>(dataBytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            return@withContext BackupResult.Failure("备份数据格式无法解析：${e.message ?: "未知错误"}")
        }
        val media = LinkedHashMap<String, ByteArray>()
        var rejectedModels = 0
        entries.forEach { (name, content) ->
            if (!name.startsWith(MEDIA_PREFIX)) return@forEach
            val path = name.removePrefix(MEDIA_PREFIX)
            if (!BackupValidator.isSafeMediaPath(path)) return@forEach
            if (com.aichat.app.data.rolemodel.RoleModelRefs.isRef(path)) {
                // 人物文件先做结构校验，损坏或超限的包内文件直接拒绝，不写入私有目录。
                if (content.size > com.aichat.app.data.rolemodel.RoleModelValidator.MAX_BYTES ||
                    com.aichat.app.data.rolemodel.RoleModelValidator.validate(content) !is com.aichat.app.data.rolemodel.RoleModelCheck.Valid
                ) {
                    rejectedModels++
                    return@forEach
                }
            }
            media[path] = content
        }
        when (val v = BackupValidator.validate(file)) {
            is BackupValidation.Invalid -> BackupResult.Failure(v.message)
            is BackupValidation.Valid -> applyImport(
                v.file, media,
                v.warnings + if (rejectedModels > 0) listOf("跳过 $rejectedModels 个无效的 3D 人物文件") else emptyList(),
            )
        }
    }

    // ---- 导出数据组装 ----

    private suspend fun buildBackupFile(): BackupFile {
        val friends = friendDao.listAll().map {
            BackupFriend(
                id = it.id, name = it.name, avatar = it.avatar, signature = it.signature,
                status = it.status, systemPrompt = it.systemPrompt, greeting = it.greeting,
                temperature = it.temperature, topP = it.topP, maxTokens = it.maxTokens,
                providerId = it.providerId, model = it.model, isBuiltin = it.isBuiltin,
                createdAt = it.createdAt, updatedAt = it.updatedAt,
                callUser = it.callUser, callSelf = it.callSelf, speakingStyle = it.speakingStyle,
                replyLength = it.replyLength, backgroundStory = it.backgroundStory,
                ttsLanguage = it.ttsLanguage, ttsVoice = it.ttsVoice, ttsRate = it.ttsRate,
                autoRead = it.autoRead, templateId = it.templateId,
                profile = com.aichat.app.domain.role.RoleProfileCodec.decode(it.profileJson)?.takeUnless { p -> p.isBlank },
            )
        }
        val threads = threadDao.listAll().map {
            BackupThread(
                id = it.id, type = it.type, friendId = it.friendId, title = it.title,
                pinned = it.pinned, muted = it.muted, summary = it.summary,
                compressedUpToMessageId = it.compressedUpToMessageId, createdAt = it.createdAt,
                summaryProviderId = it.summaryProviderId, summaryModel = it.summaryModel,
                kind = it.kind, parentThreadId = it.parentThreadId, archived = it.archived,
                shareMemories = it.shareMemories, draft = it.draft, backgroundRef = it.backgroundRef,
                accentColor = it.accentColor, updatedAt = it.updatedAt,
                maxReplyPerRound = it.maxReplyPerRound, includeHistoryImages = it.includeHistoryImages,
            )
        }
        val messages = messageDao.listAll().map {
            BackupMessage(
                id = it.id, threadId = it.threadId, senderType = it.senderType,
                senderFriendId = it.senderFriendId, contentType = it.contentType, content = it.content,
                reasoningContent = it.reasoningContent, status = it.status, model = it.model,
                errorMessage = it.errorMessage, promptTokens = it.promptTokens,
                completionTokens = it.completionTokens, createdAt = it.createdAt,
                requestId = it.requestId, updatedAt = it.updatedAt,
                replyGroupId = it.replyGroupId, variantIndex = it.variantIndex,
                activeVersion = it.activeVersion, quoteMessageId = it.quoteMessageId,
            )
        }
        val providers = providerDao.listAll().map {
            BackupProvider(
                id = it.id, type = it.type, name = it.name, baseUrl = it.baseUrl,
                modelIds = it.modelIds, defaultModel = it.defaultModel, isEnabled = it.isEnabled,
                createdAt = it.createdAt, updatedAt = it.updatedAt, allowCleartext = it.allowCleartext,
            )
        }
        val memories = memoryDao.listAll().map {
            BackupMemory(
                id = it.id, friendId = it.friendId, content = it.content, source = it.source,
                enabled = it.enabled, createdAt = it.createdAt, updatedAt = it.updatedAt,
                importance = it.importance, lastUsedAt = it.lastUsedAt, useCount = it.useCount,
                scope = it.scope,
            )
        }
        val groupMembers = groupMemberDao.listAll().map {
            com.aichat.app.data.local.BackupGroupMember(
                threadId = it.threadId, friendId = it.friendId, sortOrder = it.sortOrder,
            )
        }
        val modelConfigs = modelConfigDao.listAll().map {
            BackupModelConfig(
                providerId = it.providerId, modelId = it.modelId, contextWindow = it.contextWindow,
                maxOutputTokens = it.maxOutputTokens, supportsVision = it.supportsVision,
                supportsReasoning = it.supportsReasoning, supportsTools = it.supportsTools,
                supportsStreaming = it.supportsStreaming, updatedAt = it.updatedAt,
            )
        }
        val settings = settingsStore?.let { store ->
            val s = store.settingsSnapshot()
            BackupSettings(
                userName = s.userName,
                userAvatar = s.userAvatar,
                chatBackground = s.chatBackground,
                themeMode = s.themeMode.name,
                fontSizeScale = s.fontSizeScale,
                glassOpacity = s.glassOpacity,
                glassBlur = s.glassBlur,
            )
        }
        val favorites = favoriteDao.listAll().map {
            com.aichat.app.data.local.BackupFavorite(
                id = it.id, messageId = it.messageId, threadId = it.threadId,
                senderType = it.senderType, senderName = it.senderName, content = it.content,
                note = it.note, createdAt = it.createdAt,
            )
        }
        val attachments = attachmentDao.listAll().map {
            com.aichat.app.data.local.BackupAttachment(
                id = it.id, messageId = it.messageId, mimeType = it.mimeType,
                filePath = it.filePath, width = it.width, height = it.height,
                sizeBytes = it.sizeBytes, status = it.status, createdAt = it.createdAt,
            )
        }
        val friendCapabilities = capabilityDao.listAll().map {
            com.aichat.app.data.local.BackupFriendCapability(
                friendId = it.friendId, capabilityId = it.capabilityId, enabled = it.enabled,
                configVersion = it.configVersion, configJson = it.configJson, updatedAt = it.updatedAt,
            )
        }
        val messageCards = cardDao.listAll().map {
            com.aichat.app.data.local.BackupMessageCard(
                cardId = it.cardId, messageId = it.messageId, threadId = it.threadId,
                ownerFriendId = it.ownerFriendId, type = it.type, schemaVersion = it.schemaVersion,
                payloadJson = it.payloadJson, state = it.state, resultJson = it.resultJson,
                businessRef = it.businessRef, sourceActionId = it.sourceActionId,
                createdAt = it.createdAt, updatedAt = it.updatedAt,
            )
        }
        val moodEntries = moodEntryDao.listAll().map {
            com.aichat.app.data.local.BackupMoodEntry(
                id = it.id, ownerFriendId = it.ownerFriendId, mood = it.mood, note = it.note,
                entryDate = it.entryDate, createdAt = it.createdAt, updatedAt = it.updatedAt,
                sourceMessageId = it.sourceMessageId,
            )
        }
        val importantEvents = importantEventDao.listAll().map {
            com.aichat.app.data.local.BackupImportantEvent(
                id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, detail = it.detail,
                shareable = it.shareable, createdAt = it.createdAt, updatedAt = it.updatedAt,
                sourceMessageId = it.sourceMessageId, occurredAt = it.occurredAt, outcome = it.outcome,
                followUp = it.followUp, askedAt = it.askedAt,
            )
        }
        val plans = planItemDao.listAll().map {
            com.aichat.app.data.local.BackupPlan(
                id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, constraints = it.constraints,
                content = it.content, state = it.state, version = it.version, changeNote = it.changeNote,
                history = it.history, createdAt = it.createdAt, updatedAt = it.updatedAt,
                sourceMessageId = it.sourceMessageId,
            )
        }
        val studyTopics = studyDao.listAllTopics().map {
            com.aichat.app.data.local.BackupStudyTopic(
                id = it.id, ownerFriendId = it.ownerFriendId, subject = it.subject, title = it.title,
                createdAt = it.createdAt, updatedAt = it.updatedAt,
            )
        }
        val studyAttempts = studyDao.listAllAttempts().map {
            com.aichat.app.data.local.BackupStudyAttempt(
                id = it.id, ownerFriendId = it.ownerFriendId, topicId = it.topicId, topicTitle = it.topicTitle,
                questionType = it.questionType, question = it.question, userAnswer = it.userAnswer,
                correct = it.correct, correctAnswer = it.correctAnswer, explanation = it.explanation,
                evaluationSource = it.evaluationSource, createdAt = it.createdAt, sourceMessageId = it.sourceMessageId,
            )
        }
        val todoItems = todoDao.listAll().map {
            com.aichat.app.data.local.BackupTodoItem(
                id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, notes = it.notes,
                status = it.status, priority = it.priority, dueAt = it.dueAt, createdAt = it.createdAt,
                updatedAt = it.updatedAt, completedAt = it.completedAt, sourceMessageId = it.sourceMessageId,
                reminderId = it.reminderId,
            )
        }
        val reminders = reminderDao.listAll().map {
            com.aichat.app.data.local.BackupReminder(
                id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, note = it.note,
                remindAt = it.remindAt, timeZone = it.timeZone, status = it.status,
                scheduleState = it.scheduleState, createdAt = it.createdAt, updatedAt = it.updatedAt,
                firedAt = it.firedAt, sourceMessageId = it.sourceMessageId,
            )
        }
        val friendModels = friendModelDao.listAll().map {
            com.aichat.app.data.local.BackupFriendModel(
                friendId = it.friendId, modelRef = it.modelRef, updatedAt = it.updatedAt,
                outfit = com.aichat.app.data.rolemodel.RoleOutfit.sanitize(it.outfit)
                    .takeUnless { key -> key == com.aichat.app.data.rolemodel.RoleOutfit.DEFAULT },
            )
        }
        return BackupFile(
            exportedAt = System.currentTimeMillis(),
            friends = friends,
            threads = threads,
            messages = messages,
            memories = memories,
            groupMembers = groupMembers,
            providers = providers,
            modelConfigs = modelConfigs,
            settings = settings,
            favorites = favorites,
            attachments = attachments,
            friendCapabilities = friendCapabilities,
            messageCards = messageCards,
            moodEntries = moodEntries,
            importantEvents = importantEvents,
            studyTopics = studyTopics,
            studyAttempts = studyAttempts,
            todoItems = todoItems,
            reminders = reminders,
            plans = plans,
            friendModels = friendModels,
        )
    }

    private fun collectMediaPaths(file: BackupFile, includeMedia: Boolean): List<String> {
        if (!includeMedia) return emptyList()
        val paths = LinkedHashSet<String>()
        file.friends.forEach { if (AvatarRefs.isImageRef(it.avatar)) paths += it.avatar }
        file.settings?.let { s ->
            if (AvatarRefs.isImageRef(s.userAvatar)) paths += s.userAvatar
            if (BackgroundRefs.isImageRef(s.chatBackground)) paths += s.chatBackground
        }
        // 图片附件（仅当附件属于随包导出的消息）。
        val messageIds = file.messages.map { it.id }.toSet()
        file.attachments.forEach { a ->
            if (a.messageId in messageIds && com.aichat.app.data.attachment.AttachmentRefs.isAttachmentRef(a.filePath)) {
                paths += a.filePath
            }
        }
        // 3D 人物文件（仅当绑定属于随包导出的好友）。
        val friendIds = file.friends.map { it.id }.toSet()
        file.friendModels.forEach { m ->
            val ref = m.modelRef
            if (m.friendId in friendIds && com.aichat.app.data.rolemodel.RoleModelRefs.isRef(ref)) {
                paths += ref!!
            }
        }
        val store = mediaStore ?: return emptyList()
        return paths.filter { store.read(it) != null }
    }

    // ---- 导入：单事务 + 回滚 ----

    private suspend fun applyImport(
        file: BackupFile,
        media: Map<String, ByteArray>,
        warnings: List<String>,
    ): BackupResult = try {
        val stats = tx.run { importInTransaction(file, media) }
        BackupResult.Success(
            stats.copy(
                mediaFiles = media.size,
                warnings = warnings + stats.warnings,
            )
        )
    } catch (e: Exception) {
        BackupResult.Failure("导入失败，已回滚全部更改：${e.message ?: "未知错误"}")
    }

    private suspend fun importInTransaction(file: BackupFile, media: Map<String, ByteArray>): BackupStats {
        val importedPaths = mutableListOf<String>()
        val store = mediaStore
        var mediaCount = 0
        var attachmentCount = 0
        return try {
            if (store != null && media.isNotEmpty()) {
                media.forEach { (path, bytes) ->
                    if (store.write(path, bytes)) {
                        importedPaths += path
                        mediaCount++
                    }
                }
            }
            // v9 的人物文件：无媒体存储时仍可依赖本地已有文件；下面绑定恢复时用 roleModelStore 检查存在性。
            val friendIds = file.friends.map { it.id }.toSet()
            val threadIds = file.threads.map { it.id }.toSet()
            var overwritten = 0
            var skippedStale = 0

            file.friends.forEach { f ->
                if (friendDao.findById(f.id) != null) overwritten++
                // 图片头像是设备本地文件；ZIP 已带回文件或本地已有则保留，否则回退为默认 emoji。
                val avatar = if (AvatarRefs.isImageRef(f.avatar) && f.avatar !in media && !avatarChecker.exists(f.avatar)) {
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
                        callUser = f.callUser, callSelf = f.callSelf, speakingStyle = f.speakingStyle,
                        replyLength = f.replyLength, backgroundStory = f.backgroundStory,
                        ttsLanguage = f.ttsLanguage, ttsVoice = f.ttsVoice, ttsRate = f.ttsRate,
                        autoRead = f.autoRead,
                        templateId = f.templateId,
                        profileJson = f.profile?.takeUnless { it.isBlank }?.let { com.aichat.app.domain.role.RoleProfileCodec.encode(it) },
                    )
                )
            }

            val messagesByThread = file.messages
                .filter { it.threadId in threadIds }
                .groupBy { it.threadId }
            val cursorValid = file.messages.associate { it.id to it.threadId }

            file.threads.forEach { t ->
                if (threadDao.findById(t.id) != null) overwritten++
                val raw = messagesByThread[t.id].orEmpty()
                val normalized = raw.map { m ->
                    if (m.status == MessageStatus.STREAMING.name) {
                        skippedStale++
                        m.copy(status = MessageStatus.INTERRUPTED.name)
                    } else m
                }
                val lastEffective = normalized
                    .filter { PreviewPolicy.isEffectivePreview(it.toEntity()) }
                    .maxWithOrNull(compareBy<BackupMessage> { it.createdAt }.thenBy { it.updatedAt })
                val cursor = t.compressedUpToMessageId?.takeIf { c -> cursorValid[c] == t.id }
                val summary = if (t.compressedUpToMessageId != null && cursor == null) null else t.summary
                threadDao.upsert(
                    ThreadEntity(
                        id = t.id, type = t.type, friendId = t.friendId, title = t.title,
                        lastMessagePreview = lastEffective?.let { PreviewPolicy.previewOf(it.toEntity()) },
                        lastMessageAt = lastEffective?.let { maxOf(it.createdAt, it.updatedAt) } ?: t.createdAt,
                        pinned = t.pinned, muted = t.muted, unreadCount = 0,
                        summary = summary, compressedUpToMessageId = cursor,
                        createdAt = t.createdAt,
                        summaryProviderId = t.summaryProviderId, summaryModel = t.summaryModel,
                        kind = t.kind.ifBlank { if (t.type == "GROUP") "GROUP" else "PRIMARY" },
                        parentThreadId = t.parentThreadId, archived = t.archived,
                        shareMemories = t.shareMemories, draft = t.draft,
                        backgroundRef = t.backgroundRef, accentColor = t.accentColor,
                        updatedAt = if (t.updatedAt > 0) t.updatedAt else t.createdAt,
                        maxReplyPerRound = t.maxReplyPerRound,
                        includeHistoryImages = t.includeHistoryImages,
                    )
                )
            }

            file.messages.forEach { m ->
                if (m.threadId !in threadIds) return@forEach
                val status = if (m.status == MessageStatus.STREAMING.name) MessageStatus.INTERRUPTED.name else m.status
                val groupId = m.replyGroupId ?: if (m.senderType == "USER") m.id else null
                messageDao.upsert(
                    MessageEntity(
                        id = m.id, threadId = m.threadId, senderType = m.senderType,
                        senderFriendId = m.senderFriendId, contentType = m.contentType,
                        content = m.content, reasoningContent = m.reasoningContent,
                        status = status, model = m.model, errorMessage = m.errorMessage,
                        promptTokens = m.promptTokens, completionTokens = m.completionTokens,
                        createdAt = m.createdAt,
                        requestId = m.requestId,
                        updatedAt = if (m.updatedAt > 0) m.updatedAt else m.createdAt,
                        replyGroupId = groupId,
                        variantIndex = m.variantIndex,
                        activeVersion = m.activeVersion,
                        quoteMessageId = m.quoteMessageId,
                    )
                )
            }

            // 附件元数据：消息存在且路径安全；文件恢复后为 READY，缺失标记 MISSING。
            val validMessageIds = file.messages.filter { it.threadId in threadIds }.map { it.id }.toSet()
            val attachmentEntities = file.attachments
                .filter { it.messageId in validMessageIds && com.aichat.app.data.attachment.AttachmentRefs.isAttachmentRef(it.filePath) }
                .map { a ->
                    val recovered = a.filePath in media || attachmentChecker.exists(a.filePath)
                    com.aichat.app.data.local.AttachmentEntity(
                        id = a.id, messageId = a.messageId, mimeType = a.mimeType,
                        filePath = a.filePath, width = a.width, height = a.height,
                        sizeBytes = a.sizeBytes,
                        status = if (recovered) "READY" else "MISSING",
                        createdAt = a.createdAt,
                    )
                }
            if (attachmentEntities.isNotEmpty()) attachmentDao.upsertAll(attachmentEntities)
            attachmentCount = attachmentEntities.size

            file.providers.forEach { p ->
                if (providerDao.findById(p.id) != null) overwritten++
                providerDao.upsert(
                    ProviderEntity(
                        id = p.id, type = p.type, name = p.name, baseUrl = p.baseUrl,
                        modelIds = p.modelIds, defaultModel = p.defaultModel, isEnabled = p.isEnabled,
                        createdAt = p.createdAt, updatedAt = p.updatedAt,
                        allowCleartext = p.allowCleartext,
                    )
                )
            }

            file.memories.forEach { m ->
                if (m.scope != "GLOBAL" && m.friendId !in friendIds) return@forEach
                if (memoryDao.findById(m.id) != null) overwritten++
                memoryDao.upsert(
                    MemoryEntity(
                        id = m.id, friendId = m.friendId, content = m.content, source = m.source,
                        enabled = m.enabled, createdAt = m.createdAt, updatedAt = m.updatedAt,
                        importance = m.importance.coerceIn(1, 5), lastUsedAt = m.lastUsedAt, useCount = m.useCount,
                        scope = if (m.scope == "GLOBAL") "GLOBAL" else "friend",
                    )
                )
            }

            val validMembers = file.groupMembers.filter { it.threadId in threadIds && it.friendId in friendIds }
            if (validMembers.isNotEmpty()) {
                groupMemberDao.upsertAll(
                    validMembers.map {
                        com.aichat.app.data.local.GroupMemberEntity(it.threadId, it.friendId, it.sortOrder)
                    }
                )
            }

            file.modelConfigs.forEach { c ->
                modelConfigDao.upsert(
                    ModelConfigEntity(
                        providerId = c.providerId, modelId = c.modelId, contextWindow = c.contextWindow,
                        maxOutputTokens = c.maxOutputTokens, supportsVision = c.supportsVision,
                        supportsReasoning = c.supportsReasoning, supportsTools = c.supportsTools,
                        supportsStreaming = c.supportsStreaming, updatedAt = c.updatedAt,
                    )
                )
            }

            file.settings?.let { s ->
                settingsStore?.applyBackupSettings(
                    s,
                    hasAvatarMedia = s.userAvatar in media || !AvatarRefs.isImageRef(s.userAvatar),
                    hasBackgroundMedia = s.chatBackground in media || !BackgroundRefs.isImageRef(s.chatBackground),
                )
            }

            file.favorites.forEach { f ->
                if (f.threadId !in threadIds) return@forEach
                favoriteDao.upsert(
                    com.aichat.app.data.local.FavoriteEntity(
                        id = f.id, messageId = f.messageId, threadId = f.threadId,
                        senderType = f.senderType, senderName = f.senderName, content = f.content,
                        note = f.note, createdAt = f.createdAt,
                    )
                )
            }

            // 能力开关：只恢复配置，不触发任何自动调用；未知能力 ID 由策略层忽略。
            val validCapabilities = file.friendCapabilities.filter { it.friendId in friendIds }
            if (validCapabilities.isNotEmpty()) {
                capabilityDao.upsertAll(
                    validCapabilities.map {
                        com.aichat.app.data.local.FriendCapabilityEntity(
                            friendId = it.friendId, capabilityId = it.capabilityId,
                            enabled = it.enabled, configVersion = it.configVersion,
                            configJson = it.configJson, updatedAt = it.updatedAt,
                        )
                    }
                )
            }

            // 互动卡片：只还原持久化状态与结果，不自动重放任何动作、不创建业务记录。
            val validCardMessageIds = file.messages
                .filter { it.threadId in threadIds && it.status == MessageStatus.COMPLETE.name }
                .map { it.id }
                .toSet()
            val validCards = file.messageCards.filter { it.messageId in validCardMessageIds }
            if (validCards.isNotEmpty()) {
                cardDao.upsertAll(
                    validCards.map {
                        com.aichat.app.data.local.MessageCardEntity(
                            cardId = it.cardId, messageId = it.messageId, threadId = it.threadId,
                            ownerFriendId = it.ownerFriendId, type = it.type, schemaVersion = it.schemaVersion,
                            payloadJson = it.payloadJson, state = it.state, resultJson = it.resultJson,
                            businessRef = it.businessRef, sourceActionId = it.sourceActionId,
                            createdAt = it.createdAt, updatedAt = it.updatedAt,
                        )
                    }
                )
            }

            // 角色业务数据（v6）：只还原数据库记录，不重新排程提醒、不重放动作、不触发模型请求。
            val validMoods = file.moodEntries.filter { it.ownerFriendId in friendIds }
            if (validMoods.isNotEmpty()) {
                moodEntryDao.upsertAll(
                    validMoods.map {
                        com.aichat.app.data.local.MoodEntryEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, mood = it.mood, note = it.note,
                            entryDate = it.entryDate, createdAt = it.createdAt, updatedAt = it.updatedAt,
                            sourceMessageId = it.sourceMessageId,
                        )
                    }
                )
            }
            val validEvents = file.importantEvents.filter { it.ownerFriendId in friendIds }
            if (validEvents.isNotEmpty()) {
                importantEventDao.upsertAll(
                    validEvents.map {
                        com.aichat.app.data.local.ImportantEventEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, detail = it.detail,
                            shareable = it.shareable, createdAt = it.createdAt, updatedAt = it.updatedAt,
                            sourceMessageId = it.sourceMessageId, occurredAt = it.occurredAt, outcome = it.outcome,
                            followUp = com.aichat.app.domain.model.EventFollowUp.normalize(it.followUp),
                            askedAt = it.askedAt,
                        )
                    }
                )
            }
            val validPlans = file.plans.filter { it.ownerFriendId in friendIds }
            if (validPlans.isNotEmpty()) {
                planItemDao.upsertAll(
                    validPlans.map {
                        com.aichat.app.data.local.PlanItemEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, title = it.title,
                            constraints = it.constraints, content = it.content,
                            state = if (it.state == com.aichat.app.domain.model.PlanState.CONFIRMED) {
                                com.aichat.app.domain.model.PlanState.CONFIRMED
                            } else {
                                com.aichat.app.domain.model.PlanState.DRAFT
                            },
                            version = it.version.coerceAtLeast(1), changeNote = it.changeNote, history = it.history,
                            createdAt = it.createdAt, updatedAt = it.updatedAt, sourceMessageId = it.sourceMessageId,
                        )
                    }
                )
            }
            val validTopics = file.studyTopics.filter { it.ownerFriendId in friendIds }
            if (validTopics.isNotEmpty()) {
                studyDao.upsertTopics(
                    validTopics.map {
                        com.aichat.app.data.local.StudyTopicEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, subject = it.subject, title = it.title,
                            createdAt = it.createdAt, updatedAt = it.updatedAt,
                        )
                    }
                )
            }
            val validTopicIds = validTopics.map { it.id }.toSet()
            val validAttempts = file.studyAttempts.filter { attempt ->
                attempt.ownerFriendId in friendIds && (attempt.topicId == null || attempt.topicId in validTopicIds)
            }
            if (validAttempts.isNotEmpty()) {
                studyDao.upsertAttempts(
                    validAttempts.map {
                        com.aichat.app.data.local.StudyAttemptEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, topicId = it.topicId, topicTitle = it.topicTitle,
                            questionType = it.questionType, question = it.question, userAnswer = it.userAnswer,
                            correct = it.correct, correctAnswer = it.correctAnswer, explanation = it.explanation,
                            evaluationSource = it.evaluationSource, createdAt = it.createdAt, sourceMessageId = it.sourceMessageId,
                        )
                    }
                )
            }
            val validTodos = file.todoItems.filter { it.ownerFriendId in friendIds }
            if (validTodos.isNotEmpty()) {
                todoDao.upsertAll(
                    validTodos.map {
                        com.aichat.app.data.local.TodoItemEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, notes = it.notes,
                            status = it.status, priority = it.priority.coerceIn(1, 3), dueAt = it.dueAt,
                            createdAt = it.createdAt, updatedAt = it.updatedAt, completedAt = it.completedAt,
                            sourceMessageId = it.sourceMessageId, reminderId = it.reminderId,
                        )
                    }
                )
            }
            val validReminders = file.reminders.filter { it.ownerFriendId in friendIds }
            if (validReminders.isNotEmpty()) {
                // 恢复提醒只保存记录；状态保持原样，应用启动时 rescheduleAllPending 会对仍 SCHEDULED 且未来的提醒重新排程。
                reminderDao.upsertAll(
                    validReminders.map {
                        com.aichat.app.data.local.ReminderEntity(
                            id = it.id, ownerFriendId = it.ownerFriendId, title = it.title, note = it.note,
                            remindAt = it.remindAt, timeZone = it.timeZone, status = it.status,
                            scheduleState = it.scheduleState, createdAt = it.createdAt, updatedAt = it.updatedAt,
                            firedAt = it.firedAt, sourceMessageId = it.sourceMessageId,
                        )
                    }
                )
            }
            // 3D 模型绑定（v9）与内置穿搭（v10）：只还原合法且文件可用（随包带回或本地已存在）的引用；
            // 缺失/不合法的引用跳过并保留原有绑定，不覆盖好友其他资料。只有穿搭、没有模型引用的记录同样恢复。
            var skippedModels = 0
            val restoredModels = ArrayList<com.aichat.app.data.local.FriendModelEntity>()
            file.friendModels.forEach { binding ->
                if (binding.friendId !in friendIds) return@forEach
                val ref = binding.modelRef
                val outfit = com.aichat.app.data.rolemodel.RoleOutfit.sanitize(binding.outfit)
                    .takeUnless { key -> key == com.aichat.app.data.rolemodel.RoleOutfit.DEFAULT }
                val updatedAt = if (binding.updatedAt > 0) binding.updatedAt else System.currentTimeMillis()
                if (ref != null) {
                    if (!com.aichat.app.data.rolemodel.RoleModelRefs.isRef(ref)) return@forEach
                    if (ref !in media && roleModelStore?.exists(ref) != true) {
                        skippedModels++
                        return@forEach
                    }
                    restoredModels += com.aichat.app.data.local.FriendModelEntity(
                        friendId = binding.friendId, modelRef = ref, updatedAt = updatedAt, outfit = outfit,
                    )
                } else if (outfit != null) {
                    restoredModels += com.aichat.app.data.local.FriendModelEntity(
                        friendId = binding.friendId, modelRef = null, updatedAt = updatedAt, outfit = outfit,
                    )
                }
            }
            if (restoredModels.isNotEmpty()) {
                friendModelDao.upsertAll(restoredModels)
            }

            BackupStats(
                friends = file.friends.size,
                threads = file.threads.size,
                messages = file.messages.count { it.threadId in threadIds },
                providers = file.providers.size,
                memories = file.memories.count { it.friendId in friendIds },
                modelConfigs = file.modelConfigs.size,
                attachments = attachmentCount,
                cards = validCards.size,
                capabilities = validCapabilities.size,
                moods = validMoods.size,
                events = validEvents.size,
                plans = validPlans.size,
                studyTopics = validTopics.size,
                studyAttempts = validAttempts.size,
                todos = validTodos.size,
                reminders = validReminders.size,
                mediaFiles = mediaCount,
                models = restoredModels.count { it.modelRef != null },
                skippedStaleStreaming = skippedStale,
                overwritten = overwritten,
                warnings = if (skippedModels > 0) {
                    listOf("跳过 $skippedModels 个缺失文件的 3D 模型绑定，相关好友继续使用内置人物")
                } else {
                    emptyList()
                },
            )
        } catch (e: Exception) {
            // 数据库事务回滚后，清理本次已写入的媒体文件，避免残留。
            importedPaths.forEach { path -> store?.delete(path) }
            throw e
        }
    }

    private fun BackupMessage.toEntity(): MessageEntity = MessageEntity(
        id = id, threadId = threadId, senderType = senderType, senderFriendId = senderFriendId,
        contentType = contentType, content = content, reasoningContent = reasoningContent,
        status = status, model = model, errorMessage = errorMessage,
        promptTokens = promptTokens, completionTokens = completionTokens, createdAt = createdAt,
        requestId = requestId, updatedAt = updatedAt,
        replyGroupId = replyGroupId ?: if (senderType == "USER") id else null,
        variantIndex = variantIndex, activeVersion = activeVersion, quoteMessageId = quoteMessageId,
    )

    // ---- ZIP 工具 ----

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            (bytes[2].toInt() == 3 || bytes[2].toInt() == 5 || bytes[2].toInt() == 7) && bytes[3].toInt() == 4

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var total = 0L
            while (true) {
                val entry: ZipEntry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                if (name.startsWith(MEDIA_PREFIX) && !BackupValidator.isSafeMediaPath(name.removePrefix(MEDIA_PREFIX))) {
                    throw IllegalArgumentException("备份包包含非法媒体路径：$name")
                }
                val content = zip.readBytes()
                total += content.size
                if (total > MAX_ZIP_DECOMPRESSED_BYTES) throw IllegalArgumentException("备份包解压后过大")
                if (name == MANIFEST_ENTRY || name == DATA_ENTRY || name.startsWith(MEDIA_PREFIX)) {
                    result[name] = content
                }
            }
        }
        return result
    }

    @Serializable
    data class BackupManifest(
        val schemaVersion: Int,
        val exportedAt: Long,
        val mediaPaths: List<String> = emptyList(),
    )

    private companion object {
        const val MANIFEST_ENTRY = "manifest.json"
        const val DATA_ENTRY = "data.json"
        const val MEDIA_PREFIX = "media/"
        const val MAX_ZIP_DECOMPRESSED_BYTES = 256L * 1024 * 1024
    }
}
