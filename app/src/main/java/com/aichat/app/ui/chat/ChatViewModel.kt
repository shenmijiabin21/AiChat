package com.aichat.app.ui.chat

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.attachment.AttachmentStore
import com.aichat.app.data.local.AttachmentEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.GroupRepository
import com.aichat.app.data.repository.MaintenanceRepository
import com.aichat.app.data.repository.MemoryRepository
import com.aichat.app.data.voice.SystemTtsProvider
import com.aichat.app.di.AppSingleton
import com.aichat.app.di.ApplicationScope
import com.aichat.app.domain.chat.ChatGenerationManager
import com.aichat.app.domain.chat.GenerationSnapshot
import com.aichat.app.domain.chat.ReplyFinalizer
import com.aichat.app.domain.chat.ReplyOutcome
import com.aichat.app.domain.group.GroupReplyOrchestrator
import com.aichat.app.domain.group.GroupRoundTracker
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.ModelConfig
import com.aichat.app.domain.model.PendingAttachment
import com.aichat.app.domain.model.StreamEvent
import com.aichat.app.domain.model.ThreadType
import com.aichat.app.domain.model.VisionGate
import com.aichat.app.domain.prompt.ContextBuilder
import com.aichat.app.domain.prompt.GroupPromptBuilder
import com.aichat.app.domain.prompt.HistoryImageLoader
import com.aichat.app.domain.prompt.MemoryRecall
import com.aichat.app.domain.prompt.MessageContentCodec
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.CapabilityPrompt
import com.aichat.app.domain.role.CardGate
import com.aichat.app.domain.role.ContextReference
import com.aichat.app.domain.role.ContextScope
import com.aichat.app.domain.role.LocalTimePrompt
import com.aichat.app.domain.role.RoleCapabilityPolicy
import com.aichat.app.domain.role.RoleContextBuilder
import com.aichat.app.domain.role.RoleContextBundle
import com.aichat.app.domain.role.RoleFocus
import com.aichat.app.domain.role.RoleInteractionEvent
import com.aichat.app.domain.role.RoleInteractionGate
import com.aichat.app.domain.voice.SpeechTextSanitizer
import com.aichat.app.domain.voice.SttProvider
import com.aichat.app.domain.voice.SttResult
import com.aichat.app.domain.voice.TtsResult
import com.aichat.app.domain.voice.VoiceProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

data class ChatUiState(
    val threadId: String = "",
    /** 私聊对象（群聊时为 null）。 */
    val friend: Friend? = null,
    /** 群聊标题（私聊时为 null）。 */
    val groupTitle: String? = null,
    /** 群聊成员（按群成员顺序）；私聊时为空。 */
    val groupMembers: List<Friend> = emptyList(),
    val isGroup: Boolean = false,
    val messages: List<Message> = emptyList(),
    val streamingMessageId: String? = null,
    val streamingContent: String = "",
    val streamingReasoning: String = "",
    val input: String = "",
    val editingMessageId: String? = null,
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
    /** 会话无效（不存在或已被删除）时显示不可用状态，禁止发送。 */
    val invalidThread: Boolean = false,
    /** 当前会话（可能为话题）；用于标题、草稿、独立主题等。 */
    val thread: com.aichat.app.domain.model.ChatThread? = null,
    /** 引用回复的目标消息（发送时附带引用）。 */
    val replyTo: Message? = null,
    /** 当前会话所有消息（含所有版本）中，当前活跃版本序列用于展示。 */
    val versionsByGroup: Map<String, MessageVersionInfo> = emptyMap(),
    /** 当前用户对每条消息的收藏状态（messageId -> favoriteId）。 */
    val favoriteIds: Map<String, String> = emptyMap(),
    /** 话题列表（主私聊入口下的独立话题）。 */
    val topics: List<com.aichat.app.domain.model.ChatThread> = emptyList(),
    /** 已选待发送图片（已压缩保存到私有目录）。 */
    val pendingAttachments: List<PendingAttachment> = emptyList(),
    /** 是否把历史消息中的图片也发送给模型（默认关闭，避免重复上传历史图片）。 */
    val includeHistoryImages: Boolean = false,
    /** 群聊本轮各成员回复状态（仅群聊使用）。 */
    val groupRound: com.aichat.app.domain.group.GroupRoundSummary? = null,
    /** 语音相关：是否正在识别、是否正在朗读。 */
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    /** 群聊当前模型调用预算（每轮最多回复人数）；null 使用默认值。 */
    val maxReplyPerRound: Int? = null,
    /** 群聊存在无效 @（如 @路人甲）时提示，不自动触发全员模型调用。 */
    val groupMentionNotice: String? = null,
    /** 当前好友（私聊）实际启用的角色能力；用于快捷入口与卡片可操作状态。 */
    val enabledCapabilities: Set<String> = emptySet(),
    /** 群聊各成员的能力开关（按好友 id）；群聊卡片按所属成员的能力门控。 */
    val capabilitiesByFriend: Map<String, Set<String>> = emptyMap(),
    /** 贴心朋友：用户自行设置的本地问候提示（只填入输入框，不自动发送）。 */
    val greetingPrompts: List<String> = emptyList(),
    /** 本轮参考资料（界面可查看与单次移除）。 */
    val references: List<ContextReference> = emptyList(),
    /** 本轮被用户单次移除的参考 id。 */
    val excludedReferenceIds: Set<String> = emptySet(),
    /** 本轮快捷入口指定的继续事项类型/目标（发送后清空）。 */
    val currentFocus: RoleFocus? = null,
    /** 当前好友 3D 形象：有效本地模型引用（null = 内置人物）；[roleModelMissing] 表示原绑定文件缺失。 */
    val roleModelRef: String? = null,
    val roleModelMissing: Boolean = false,
    /** 当前好友内置人物的单品穿搭规范键（见 RoleOutfit）；导入模型不换装，保留原样。 */
    val roleOutfit: String = com.aichat.app.data.rolemodel.RoleOutfit.DEFAULT,
    /** 已复制校验、等待渲染层确认首帧的候选模型；确认后提交绑定，失败或关闭时清理。 */
    val pendingRoleModelRef: String? = null,
    /** 3D 舞台最近上报的互动近况（仅内存，已校验/去重/冷却；不写库、不触发模型请求）。 */
    val recentRoleInteractions: List<RoleInteractionEvent> = emptyList(),
) {
    /** 当前好友已启用的可用能力（按注册表顺序），用于聊天页快捷入口。 */
    val activeCapabilities: List<com.aichat.app.domain.role.CapabilitySpec>
        get() = com.aichat.app.domain.role.RoleCapabilityRegistry.available
            .filter { com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(enabledCapabilities, it.id) && !it.alwaysEnabled }
    /**
     * 界面上展示的消息：只展示活跃版本；把内存中的流式内容覆盖到对应消息上，避免逐 token 写库。
     * 用派生字段在构造时算一次（配合 copy 时传入新值），避免在 getter 里每次重组都重新 map。
     */
    val displayMessages: List<Message> = run {
        val active = if (versionsByGroup.isEmpty()) messages else messages.filter { msg ->
            val key = versionKey(msg)
            versionsByGroup[key]?.let { info -> info.activeMessageId == msg.id } ?: true
        }
        if (streamingMessageId == null) active else active.map { msg ->
            if (msg.id == streamingMessageId) {
                msg.copy(content = streamingContent, reasoningContent = streamingReasoning.ifEmpty { null })
            } else msg
        }
    }

    fun memberById(id: String?): Friend? = groupMembers.firstOrNull { it.id == id }

    /** 群聊每个成员在本轮的状态（按成员 id 快速查询）；非群聊返回 null。 */
    fun memberRoundState(friendId: String): com.aichat.app.domain.group.GroupMemberRoundState? =
        groupRound?.members?.firstOrNull { it.friendId == friendId }
}

/** 一条消息所在版本组的状态（用于左右切换与「x/y」展示）。 */
data class MessageVersionInfo(
    val groupId: String,
    val activeMessageId: String,
    val activeIndex: Int,
    val total: Int,
)

/** 与 [com.aichat.app.domain.chat.MessageVersioning.variantKey] 保持一致的界面键（含发言成员）。 */
internal fun versionKey(message: Message): String =
    "${message.replyGroupId ?: message.id}:${message.senderType.name}:${message.senderFriendId.orEmpty()}"

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    private val groupRepository: GroupRepository,
    private val messageDao: MessageDao,
    private val llmGateway: LlmGateway,
    private val maintenanceRepository: MaintenanceRepository,
    private val userPreferences: com.aichat.app.data.datastore.SettingsStore,
    private val memoryRepository: MemoryRepository,
    private val favoriteRepository: com.aichat.app.data.repository.FavoriteRepository,
    private val attachmentStore: AttachmentStore,
    private val ttsProvider: SystemTtsProvider,
    private val sttProvider: SttProvider,
    @AppSingleton private val generationManager: ChatGenerationManager,
    @ApplicationScope private val appScope: CoroutineScope,
    private val capabilityRepository: com.aichat.app.data.repository.RoleCapabilityRepository,
    private val cardRepository: com.aichat.app.data.repository.MessageCardRepository,
    private val companionRepository: com.aichat.app.data.repository.CompanionRepository,
    private val studyRepository: com.aichat.app.data.repository.StudyRepository,
    private val lifeRepository: com.aichat.app.data.repository.LifeRepository,
    private val planRepository: com.aichat.app.data.repository.PlanRepository,
    private val roleModelRepository: com.aichat.app.data.repository.RoleModelRepository,
) : ViewModel() {

    private val entryArg: String = savedStateHandle.get<String>("threadId").orEmpty()
    private val entryMessageId: String? = savedStateHandle.get<String>("messageId")?.takeIf { it.isNotBlank() }
    /** 从角色面板跳转回来时携带的快捷提示与 focus（P6-05 继续练习）。 */
    private val entryPrompt: String? = savedStateHandle.get<String>("prompt")?.takeIf { it.isNotBlank() }
    private val entryFocus: RoleFocus? = RoleFocus.parse(savedStateHandle.get<String>("focus"))
    private var threadId: String = ""
    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private val _scrollTargetMessageId = MutableStateFlow<String?>(null)
    val scrollTargetMessageId: StateFlow<String?> = _scrollTargetMessageId.asStateFlow()

    fun consumeScrollTarget() { _scrollTargetMessageId.value = null }

    /** 页面 ViewModel 被销毁时只取消观察者，不取消已提交到应用级作用域的生成任务。 */
    private val observers = mutableListOf<Job>()

    /** 由私有文件读取附件字节，供上下文组装使用；文件缺失返回 null。 */
    private val imageLoader = HistoryImageLoader { entity ->
        MessageContentCodec.AttachmentBytes(entity.mimeType, entity.filePath, attachmentStore.readBytes(entity.filePath))
    }

    /** 本轮群聊状态：按轮次记录，重试单个成员时复用同一轮。 */
    private var currentRound: com.aichat.app.domain.group.GroupRoundSummary? = null
    private var pendingRetryTarget: String? = null

    init {
        observers += viewModelScope.launch {
            val resolvedThreadId = chatRepository.ensureThreadForEntry(entryArg)
            if (resolvedThreadId == null) {
                _state.update { it.copy(threadId = entryArg, invalidThread = true) }
                return@launch
            }
            threadId = resolvedThreadId
            val thread = chatRepository.thread(resolvedThreadId)
            val isGroup = thread?.type == ThreadType.GROUP
            val friend = if (isGroup) null else chatRepository.friend(resolvedThreadId)
            _state.update {
                it.copy(
                    threadId = resolvedThreadId,
                    isGroup = isGroup,
                    friend = friend,
                    groupTitle = if (isGroup) thread?.title ?: "群聊" else null,
                    thread = thread,
                    input = thread?.draft.orEmpty(),
                    maxReplyPerRound = thread?.maxReplyPerRound,
                    includeHistoryImages = thread?.includeHistoryImages ?: false,
                )
            }
            // 草稿内存初值与已保存草稿一致，避免未编辑就清理已有草稿。
            draftValue = thread?.draft.orEmpty()
            lastPersistedDraft = draftValue
            // 从面板跳转带回来的快捷提示：填入输入框并设置本轮 focus（不自动发送）。
            if (entryPrompt != null) {
                _state.update { it.copy(input = entryPrompt, currentFocus = entryFocus) }
                draftValue = entryPrompt
            }
            chatRepository.markRead(resolvedThreadId)
            // 观察当前好友的能力开关：编辑页修改后聊天页即时更新；群聊各成员分别读取自己的配置。
            if (!isGroup && friend != null) {
                launch {
                    capabilityRepository.observeEnabled(friend.id).collect { enabled ->
                        _state.update { it.copy(enabledCapabilities = enabled) }
                    }
                }
                launch {
                    runCatching { companionRepository.greetingPrompts(friend.id).prompts }
                        .onSuccess { prompts -> _state.update { it.copy(greetingPrompts = prompts) } }
                }
                launch {
                    roleModelRepository.observeStatus(friend.id).collect { status ->
                        _state.update {
                            it.copy(
                                roleModelRef = status.ref,
                                roleModelMissing = status.missing,
                                roleOutfit = status.outfit,
                            )
                        }
                    }
                }
            }
            if (isGroup) {
                launch {
                    groupRepository.groupDetail(resolvedThreadId).collect { detail ->
                        if (detail != null) {
                            val capabilities = detail.members.associate { it.id to capabilityRepository.enabledFor(it.id) }
                            _state.update {
                                it.copy(
                                    groupTitle = detail.title,
                                    groupMembers = detail.members,
                                    maxReplyPerRound = detail.maxReplyPerRound,
                                    capabilitiesByFriend = capabilities,
                                )
                            }
                        }
                    }
                }
            }
            launch {
                chatRepository.messages(resolvedThreadId).collect { list ->
                    _state.update { it.copy(messages = list, versionsByGroup = buildVersions(list)) }
                }
            }
            // 观察应用级生成任务：从其他页面返回/进程内重建后可恢复流式进度与生成状态。
            launch {
                generationManager.active.map { it[resolvedThreadId] }
                    .collect { snapshot -> applyGenerationSnapshot(snapshot) }
            }
            // 搜索跳转到具体消息：界面在消息加载后滚动到该消息并高亮。
            if (entryMessageId != null) {
                _scrollTargetMessageId.value = entryMessageId
            }
            // 话题列表：好友主私聊显示其话题；话题自身也刷新所属好友的话题列表。
            launch {
                val parentId = thread?.parentThreadId ?: if (thread?.kind != com.aichat.app.domain.model.ThreadKind.GROUP) resolvedThreadId else null
                if (parentId != null && !isGroup) {
                    _state.update { it.copy(topics = chatRepository.topics(parentId)) }
                }
            }
            loadGroupRoundFromHistory(isGroup)
        }
    }

    /** 进程内重建页面时，从当前群聊最新一轮回复恢复各成员状态（已完成/失败/跳过）。 */
    private fun loadGroupRoundFromHistory(isGroup: Boolean) {
        if (!isGroup) return
        viewModelScope.launch {
            val thread = chatRepository.thread(threadId) ?: return@launch
            val messages = chatRepository.listMessageEntities(threadId)
            val lastUser = messages.lastOrNull { it.senderType == MessageSender.USER.name } ?: return@launch
            val roundMessages = messages.filter { it.replyGroupId == lastUser.id && it.senderType == MessageSender.FRIEND.name }
            if (roundMessages.isEmpty()) return@launch
            // 同一成员可能有多个版本，取每个成员最新一条（活跃版本优先）。
            val latestByMember = roundMessages
                .groupBy { it.senderFriendId.orEmpty() }
                .mapValues { (_, list) -> list.firstOrNull { it.activeVersion } ?: list.maxByOrNull { it.createdAt }!! }
            val members = _state.value.groupMembers.ifEmpty { groupRepository.members(threadId) }
            val summary = GroupRoundTracker.start(lastUser.id, lastUser.id, members.map { it.id }).let { base ->
                latestByMember.values.fold(base) { acc, msg ->
                    when (msg.status) {
                        MessageStatus.COMPLETE.name -> GroupRoundTracker.markCompleted(
                            acc, msg.senderFriendId.orEmpty(), msg.id, msg.model, msg.promptTokens, msg.completionTokens,
                        )
                        MessageStatus.ERROR.name, MessageStatus.INTERRUPTED.name -> GroupRoundTracker.markFailed(
                            acc, msg.senderFriendId.orEmpty(), msg.errorMessage ?: "生成失败", msg.id,
                        )
                        else -> acc
                    }
                }
            }
            currentRound = summary
            _state.update { it.copy(groupRound = summary) }
        }
    }

    /** 计算每个（回复组 + 发送者类型 + 发言成员）的活跃版本与序号，供界面左右切换与「x/y」显示。 */
    private fun buildVersions(list: List<Message>): Map<String, MessageVersionInfo> {
        val groups = list.groupBy { versionKey(it) }
        val result = HashMap<String, MessageVersionInfo>()
        groups.forEach { (key, group) ->
            val sorted = group.sortedBy { it.variantIndex }
            if (sorted.size <= 1) return@forEach
            val active = sorted.firstOrNull { it.activeVersion } ?: sorted.first()
            val index = sorted.indexOfFirst { it.id == active.id }
            val groupId = active.replyGroupId ?: active.id
            result[key] = MessageVersionInfo(
                groupId = groupId,
                activeMessageId = active.id,
                activeIndex = index + 1,
                total = sorted.size,
            )
        }
        return result
    }

    private fun applyGenerationSnapshot(snapshot: GenerationSnapshot?) {
        _state.update { current ->
            if (snapshot != null) {
                current.copy(
                    isGenerating = true,
                    streamingMessageId = snapshot.messageId ?: current.streamingMessageId,
                    streamingContent = snapshot.content,
                    streamingReasoning = snapshot.reasoning,
                )
            } else {
                current.copy(isGenerating = false, streamingMessageId = null, streamingContent = "", streamingReasoning = "")
            }
        }
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value, errorMessage = null) }
        // 输入草稿防抖写入：不无意义地每字写库，这里只更新内存态，落库交给 persistDraft。
        draftValue = value
    }

    private var draftValue: String = ""

    /** 保存草稿（界面退出/页面销毁时调用）；只有草稿内容变化时才写库，空串清除草稿。 */
    fun persistDraft() {
        val target = threadId
        if (target.isBlank()) return
        val pending = draftValue
        if (pending == lastPersistedDraft) return
        lastPersistedDraft = pending
        viewModelScope.launch {
            runCatching { chatRepository.setDraft(target, pending.takeIf { it.isNotBlank() }) }
        }
    }

    private var lastPersistedDraft: String = ""

    // ---- 图片消息（P2-01） ----

    /** 选图后调用：压缩去 EXIF 保存到私有目录，加入待发送列表。 */
    fun addImage(uri: Uri) {
        if (_state.value.invalidThread) return
        viewModelScope.launch {
            val saved = attachmentStore.saveFromUri(uri)
            if (saved == null) {
                _state.update { it.copy(errorMessage = "无法读取所选图片") }
                return@launch
            }
            val current = _state.value.pendingAttachments
            if (current.size >= MAX_PENDING_IMAGES) {
                attachmentStore.delete(saved.filePath)
                _state.update { it.copy(errorMessage = "一条消息最多附带 $MAX_PENDING_IMAGES 张图片") }
                return@launch
            }
            _state.update { it.copy(pendingAttachments = current + saved, errorMessage = null) }
        }
    }

    fun removePendingImage(id: String) {
        val current = _state.value.pendingAttachments
        val target = current.firstOrNull { it.id == id } ?: return
        attachmentStore.delete(target.filePath)
        _state.update { it.copy(pendingAttachments = current.filterNot { it.id == id }) }
    }

    fun setIncludeHistoryImages(include: Boolean) {
        _state.update { it.copy(includeHistoryImages = include) }
        if (threadId.isNotBlank()) {
            viewModelScope.launch { runCatching { chatRepository.setIncludeHistoryImages(threadId, include) } }
        }
    }

    /** 当前模型对图片输入的接收能力；用于发送前门控与 UI 提示。 */
    private suspend fun currentVisionGate(friend: Friend?): VisionGate {
        if (friend == null) return VisionGate.SUPPORTED // 群聊按各成员分别判断
        val resolution = chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready
            ?: return VisionGate.UNKNOWN
        return chatRepository.visionGate(resolution.providerId, resolution.model)
    }

    fun send() {
        if (_state.value.invalidThread) return
        val editingId = _state.value.editingMessageId
        if (editingId != null) {
            submitEdit(editingId)
            return
        }
        val text = _state.value.input.trim()
        val pendingImages = _state.value.pendingAttachments
        if ((text.isEmpty() && pendingImages.isEmpty()) || threadId.isBlank()) return
        val requestId = UUID.randomUUID().toString()
        val quoteId = _state.value.replyTo?.id
        // 同步原子占用发送资格：快速双击第二次直接返回；清空输入在占用成功之后。
        if (!generationManager.tryAcquire(GenerationSnapshot(requestId = requestId, threadId = threadId))) return
        _state.update { it.copy(input = "", replyTo = null, pendingAttachments = emptyList(), groupMentionNotice = null) }
        draftValue = ""
        lastPersistedDraft = ""
        viewModelScope.launch { runCatching { chatRepository.setDraft(threadId, null) } }
        launchRequest(requestId) {
            // 图片发送前门控：模型未明确配置支持视觉时不发送，避免向不支持/未知渠道上传图片后失败。
            if (pendingImages.isNotEmpty() && !_state.value.isGroup) {
                val gate = currentVisionGate(_state.value.friend)
                if (!gate.allowsVision()) {
                    // 回滚：保留文本输入与待发送图片，让用户改选模型或取消图片。
                    _state.update {
                        it.copy(
                            input = text,
                            pendingAttachments = pendingImages,
                            errorMessage = "${gate.label}，图片未发送。请在渠道设置中确认模型支持图片，或移除图片后重试",
                        )
                    }
                    return@launchRequest false
                }
            }
            val appended = chatRepository.appendUserMessage(threadId, text, quoteId, pendingImages)
            if (appended.isFailure) {
                attachmentStore.deleteAll(pendingImages.map { it.filePath })
                _state.update {
                    it.copy(isGenerating = false, errorMessage = appended.exceptionOrNull()?.message ?: "发送失败", input = text)
                }
                return@launchRequest false
            }
            true
        }
    }

    fun startEdit(message: Message) {
        if (message.senderType != MessageSender.USER || _state.value.isGenerating) return
        _state.update { it.copy(editingMessageId = message.id, input = message.content) }
    }

    fun cancelEdit() = _state.update { it.copy(editingMessageId = null, input = "") }

    /**
     * 编辑用户消息（P1-02）：不删除后续历史，新建该用户消息的版本并触发回复；
     * 旧版本与其后回复保留（可通过版本切换回看）。
     */
    private fun submitEdit(messageId: String) {
        val text = _state.value.input.trim()
        if (text.isEmpty() || threadId.isBlank()) return
        val requestId = UUID.randomUUID().toString()
        if (!generationManager.tryAcquire(GenerationSnapshot(requestId = requestId, threadId = threadId))) return
        _state.update { it.copy(input = "", editingMessageId = null, errorMessage = null) }
        draftValue = ""
        lastPersistedDraft = ""
        launchRequest(requestId) {
            val original = messageDao.findById(messageId) ?: return@launchRequest false
            chatRepository.createEditedUserVariant(threadId, original, text)
            true
        }
    }

    /** 重新生成最后一条用户消息的回复：保留原回答作为旧版本，新建变体后重新请求。 */
    fun regenerate() {
        if (threadId.isBlank() || _state.value.invalidThread) return
        val requestId = UUID.randomUUID().toString()
        if (!generationManager.tryAcquire(GenerationSnapshot(requestId = requestId, threadId = threadId))) return
        _state.update { it.copy(errorMessage = null) }
        launchRequest(requestId) {
            val target = chatRepository.prepareRegenerateVariant(threadId) ?: return@launchRequest false
            pendingReplyGroupId = target.groupId
            true
        }
    }

    private var pendingReplyGroupId: String? = null

    /** 在回复组内左右切换版本（消息气泡上的切换按钮）。 */
    fun switchVariant(messageId: String, direction: Int) {
        if (_state.value.isGenerating) return
        viewModelScope.launch {
            val targetThread = threadId.ifBlank { return@launch }
            if (chatRepository.switchVariant(messageId, direction, targetThread)) {
                refreshFavorites()
            }
        }
    }

    fun setReplyTo(message: Message?) = _state.update { it.copy(replyTo = message) }

    fun toggleFavorite(message: Message) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            val existing = favoriteRepository.isFavorite(message.id)
            if (existing) {
                favoriteRepository.removeByMessage(message.id)
            } else {
                val senderName = if (message.senderType == MessageSender.FRIEND) {
                    if (_state.value.isGroup) _state.value.memberById(message.senderFriendId)?.name
                    else _state.value.friend?.name
                } else null
                favoriteRepository.add(
                    messageId = message.id,
                    threadId = message.threadId,
                    senderType = message.senderType.name,
                    senderName = senderName,
                    content = message.content.ifBlank { if (message.hasAttachments) "[图片]" else "" },
                )
            }
            refreshFavorites()
        }
    }

    /** 刷新收藏映射（收藏页/气泡菜单打开时使用）。 */
    fun refreshFavorites() {
        viewModelScope.launch {
            val all = favoriteRepository.all()
            _state.update { it.copy(favoriteIds = all.associate { fav -> fav.messageId to fav.id }) }
        }
    }

    // ---- 语音（P2-02） ----

    /** 点击麦克风：调用系统语音识别，结果追加到输入框；失败/不可用时提示并回退键盘。 */
    fun startListening() {
        if (_state.value.isListening || _state.value.isGenerating) return
        _state.update { it.copy(isListening = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = sttProvider.listen()) {
                is SttResult.Success -> {
                    val existing = _state.value.input
                    val merged = if (existing.isBlank()) result.text else existing.trimEnd() + " " + result.text
                    _state.update { it.copy(isListening = false, input = merged) }
                    draftValue = merged
                }
                is SttResult.Failed -> _state.update { it.copy(isListening = false, errorMessage = result.message) }
                is SttResult.Unavailable -> _state.update { it.copy(isListening = false, errorMessage = "${result.reason}，已回退键盘输入") }
                SttResult.Cancelled -> _state.update { it.copy(isListening = false) }
            }
        }
    }

    fun cancelListening() {
        sttProvider.cancel()
        _state.update { it.copy(isListening = false) }
    }

    /** 朗读一条消息（去掉 Markdown 标记后交给 TTS）；按当前角色/好友的声音配置。 */
    fun speakMessage(message: Message) {
        val speakerId = message.senderFriendId
        val friend = if (_state.value.isGroup) _state.value.memberById(speakerId) else _state.value.friend
        val profile = friend?.let { VoiceProfile.fromFriend(it) } ?: VoiceProfile()
        val text = SpeechTextSanitizer.sanitize(message.content)
        if (text.isBlank()) return
        stopSpeaking()
        _state.update { it.copy(isSpeaking = true) }
        viewModelScope.launch {
            when (val result = ttsProvider.speak(text, profile)) {
                is TtsResult.Started -> {
                    // 朗读时长按文本长度粗略估计，结束后恢复状态。
                    val estimateMs = (text.length * 180L).coerceIn(2_000L, 60_000L)
                    kotlinx.coroutines.delay(estimateMs)
                    if (!ttsProvider.isSpeaking) {
                        _state.update { it.copy(isSpeaking = false) }
                    } else {
                        waitUntilSpeechEnds()
                    }
                }
                is TtsResult.Unavailable -> _state.update { it.copy(isSpeaking = false, errorMessage = result.reason) }
                is TtsResult.Failed -> _state.update { it.copy(isSpeaking = false, errorMessage = result.message) }
            }
        }
    }

    private suspend fun waitUntilSpeechEnds() {
        var waited = 0L
        while (ttsProvider.isSpeaking && waited < 120_000L) {
            kotlinx.coroutines.delay(300L)
            waited += 300L
        }
        _state.update { it.copy(isSpeaking = false) }
    }

    fun stopSpeaking() {
        ttsProvider.stop()
        _state.update { it.copy(isSpeaking = false) }
    }

    // ---- 好友 3D 形象（多模型与好友绑定） ----

    private val _roleModelNotice = MutableStateFlow<String?>(null)
    val roleModelNotice: StateFlow<String?> = _roleModelNotice.asStateFlow()
    private var modelMessage: String?
        get() = _roleModelNotice.value
        set(value) { _roleModelNotice.value = value }

    /** 导入候选模型：仅复制并做结构校验，场景确认首帧后才提交为好友绑定。 */
    fun stageRoleModel(uri: Uri) {
        if (_state.value.friend == null) return
        modelMessage = null
        viewModelScope.launch {
            when (val result = roleModelRepository.stageFromUri(uri)) {
                is com.aichat.app.data.repository.RoleModelImport.Bound -> {
                    val previous = _state.value.pendingRoleModelRef
                    _state.update { it.copy(pendingRoleModelRef = result.ref) }
                    if (previous != null && previous != result.ref) roleModelRepository.discardIfUnreferenced(previous)
                }
                is com.aichat.app.data.repository.RoleModelImport.Failed -> {
                    modelMessage = result.message
                }
            }
        }
    }

    /** 场景已成功显示候选模型：提交绑定并清理待定状态。 */
    fun confirmRoleModel(ref: String) {
        val friendId = _state.value.friend?.id ?: return
        if (_state.value.pendingRoleModelRef != ref) return
        modelMessage = null
        viewModelScope.launch {
            val committed = runCatching { roleModelRepository.commitStaged(friendId, ref) }.getOrDefault(false)
            _state.update { if (it.pendingRoleModelRef == ref) it.copy(pendingRoleModelRef = null) else it }
            if (committed) {
                modelMessage = "已保存为该好友的 3D 形象"
            } else {
                modelMessage = "保存形象失败，已保留原形象"
                roleModelRepository.discardIfUnreferenced(ref)
            }
        }
    }

    /** 场景无法显示候选模型：保留原绑定，清理候选文件。 */
    fun rejectRoleModel(ref: String) {
        if (_state.value.pendingRoleModelRef != ref) return
        _state.update { it.copy(pendingRoleModelRef = null) }
        viewModelScope.launch { roleModelRepository.discardIfUnreferenced(ref) }
    }

    /** 关闭舞台：未提交的候选模型文件清理。 */
    fun discardPendingRoleModel() {
        val ref = _state.value.pendingRoleModelRef ?: return
        _state.update { it.copy(pendingRoleModelRef = null) }
        viewModelScope.launch { runCatching { roleModelRepository.discardIfUnreferenced(ref) } }
    }

    /** 恢复当前好友的内置默认形象。 */
    fun resetRoleModel() {
        val friendId = _state.value.friend?.id ?: return
        modelMessage = null
        discardPendingRoleModel()
        viewModelScope.launch { roleModelRepository.reset(friendId) }
    }

    /** 供 3D 舞台按白名单流式读取模型文件（已绑定或候选）。 */
    fun openRoleModel(ref: String?): java.io.InputStream? = roleModelRepository.openStream(ref)

    /**
     * 保存当前好友的内置人物穿搭（单品换装确认）。
     * 只在写入成功后更新界面状态；失败时保持原穿搭，场景由舞台按原值回滚预览。
     */
    suspend fun saveRoleOutfit(key: String): Boolean {
        val friendId = _state.value.friend?.id ?: return false
        modelMessage = null
        if (!com.aichat.app.data.rolemodel.RoleOutfit.isCanonical(key)) {
            modelMessage = "保存穿搭失败，已恢复原穿搭"
            return false
        }
        val saved = runCatching { roleModelRepository.setOutfit(friendId, key) }.getOrDefault(false)
        if (saved) {
            _state.update { it.copy(roleOutfit = key) }
            modelMessage = "已保存穿搭"
        } else {
            modelMessage = "保存穿搭失败，已恢复原穿搭"
        }
        return saved
    }

    // ---- 3D 舞台互动事件：原生端校验后的内存近况（v0.9.5） ----

    private val roleInteractionGate = RoleInteractionGate()

    /**
     * 接收 3D 舞台上报的互动事件（来源与会话已由 RoleStage 校验）：
     * - 只归于当前私聊好友与当前主角实例；演示伙伴、群聊和好友不匹配一律拒绝；
     * - 按好友 + 会话 + eventId 去重，冷却期内只保留一条；
     * - 只更新内存近况，不写数据库/长期记忆，也不触发模型请求（费用与长期规则待确认）。
     */
    fun onRoleInteraction(friendId: String, event: RoleInteractionEvent): Boolean {
        if (_state.value.isGroup) return false
        val friend = _state.value.friend ?: return false
        if (friend.id != friendId) return false
        if (!roleInteractionGate.accept(friend.id, event, System.currentTimeMillis())) return false
        _state.update {
            it.copy(recentRoleInteractions = (it.recentRoleInteractions + event).takeLast(8))
        }
        return true
    }

    /** 回复完成后按角色配置自动朗读（autoRead）；群聊只朗读最后一个完成回复的成员。 */
    private fun maybeAutoSpeak(message: Message) {
        if (message.senderType != MessageSender.FRIEND || message.content.isBlank()) return
        if (!_state.value.isGroup) {
            val friend = _state.value.friend ?: return
            if (friend.autoRead) speakMessage(message)
            return
        }
        val friend = _state.value.memberById(message.senderFriendId) ?: return
        if (friend.autoRead) speakMessage(message)
    }

    // ---- 话题操作（P1-01） ----

    fun createTopic(title: String = "新话题") {
        val friendId = _state.value.friend?.id ?: return
        viewModelScope.launch {
            val parentId = _state.value.thread?.let { it.parentThreadId ?: it.id } ?: return@launch
            chatRepository.createTopic(friendId, title)?.let { newId ->
                val topics = chatRepository.topics(parentId)
                _state.update { it.copy(topics = topics) }
                _newTopicId.value = newId
            }
        }
    }

    private val _newTopicId = MutableStateFlow<String?>(null)
    val newTopicId: StateFlow<String?> = _newTopicId.asStateFlow()
    fun consumeNewTopic() { _newTopicId.value = null }

    fun renameCurrentThread(title: String) {
        if (threadId.isBlank() || title.isBlank()) return
        viewModelScope.launch {
            chatRepository.renameThread(threadId, title)
            _state.update { it.copy(thread = it.thread?.copy(title = title.trim())) }
        }
    }

    fun archiveCurrentTopic() {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            chatRepository.setArchived(threadId, true)
            _state.update { it.copy(thread = it.thread?.copy(archived = true)) }
        }
    }

    fun deleteCurrentTopic(onDone: () -> Unit) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            if (_state.value.thread?.isTopic == true) {
                val parentId = _state.value.thread?.parentThreadId
                chatRepository.deleteTopic(threadId)
                if (parentId != null) {
                    val topics = chatRepository.topics(parentId)
                    _state.update { it.copy(topics = topics) }
                }
            }
            onDone()
        }
    }

    fun setShareMemories(share: Boolean) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            chatRepository.setShareMemories(threadId, share)
            _state.update { it.copy(thread = it.thread?.copy(shareMemories = share)) }
        }
    }

    // ---- 互动卡片（P3-02） ----

    /**
     * 判断一张卡片当前是否可操作（能力是否启用、消息是否活跃且完成、是否已处理）。
     * 界面据此决定按钮可用状态与只读提示。
     */
    fun cardGate(card: com.aichat.app.domain.card.MessageCard): CardGate {
        val message = _state.value.messages.firstOrNull { it.id == card.messageId }
        val enabled = if (_state.value.isGroup) {
            _state.value.capabilitiesByFriend[card.ownerFriendId.orEmpty()] ?: emptySet()
        } else {
            _state.value.enabledCapabilities
        }
        return RoleCapabilityPolicy.cardGate(card, message, enabled)
    }

    /** 提交选择题卡片答案：本地判分并持久化；重复点击/重建后再次提交由 actionId 幂等保护。 */
    fun submitQuizChoice(cardId: String, selectedIndex: Int) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.submitQuizChoice(cardId, selectedIndex))
        }
    }

    /** 提交多选题答案（完全匹配才算对）。 */
    fun submitQuizMulti(cardId: String, selectedIndices: Collection<Int>) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.submitQuizMultiChoice(cardId, selectedIndices))
        }
    }

    /** 提交简答题作答：先记录尝试，之后可手动或借助模型评估。 */
    fun submitShortAnswer(cardId: String, answer: String) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.submitShortAnswer(cardId, answer))
        }
    }

    /** 简答题手动修正判定（MANUAL）。 */
    fun correctShortAnswer(cardId: String, correct: Boolean) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.updateShortAnswerEvaluation(cardId, correct, "MANUAL"))
        }
    }

    /**
     * 简答题：由用户主动选择「AI 评估」——调用当前好友绑定的模型判断作答是否基本正确，
     * 结果明确标注来源为 AI（可能有误），用户可随后手动修正。模型失败时不修改判定并提示。
     */
    fun evaluateShortAnswerWithAi(cardId: String) {
        if (threadId.isBlank() || _state.value.isGroup) return
        val friend = _state.value.friend ?: return
        viewModelScope.launch {
            val card = _state.value.messages.flatMap { it.cards }.firstOrNull { it.cardId == cardId }
            val payload = card?.payloadJson?.let { com.aichat.app.domain.card.CardCodec.decodeQuizShortPayload(it) }
            val result = com.aichat.app.domain.card.CardCodec.decodeQuizShortResult(card?.resultJson)
            if (payload == null || result == null) {
                _state.update { it.copy(errorMessage = "简答题尚未提交，无法评估") }
                return@launch
            }
            val ready = chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready
            if (ready == null) {
                _state.update { it.copy(errorMessage = "没有可用的模型渠道，无法 AI 评估；可手动判定") }
                return@launch
            }
            val prompt = buildString {
                append("请判断学生的简答题作答是否正确（只要意思基本正确即可判为正确）。")
                append("只输出一行 JSON：{\"correct\":true 或 false,\"reason\":\"一句话说明\"}，不要输出其他内容。\n\n")
                append("题目：").append(payload.question).append('\n')
                if (payload.referenceAnswer.isNotBlank()) append("参考答案：").append(payload.referenceAnswer).append('\n')
                append("学生作答：").append(result.answer)
            }
            val response = runCatching {
                chatRepository.completeOnce(ready.runtime, ready.model, listOf(ChatMessage.text(com.aichat.app.domain.model.ChatRole.USER, prompt)))
            }.getOrNull()
            val raw = response?.getOrNull()
            if (raw.isNullOrBlank()) {
                _state.update { it.copy(errorMessage = "AI 评估失败，未修改判定；可重试或手动判断") }
                return@launch
            }
            val verdict = parseAiEvaluation(raw)
            if (verdict == null) {
                _state.update { it.copy(errorMessage = "AI 评估结果无法解析，未修改判定；可手动判断") }
                return@launch
            }
            handleCardAction(
                cardRepository.updateShortAnswerEvaluation(
                    cardId, verdict.first, "AI", explanation = verdict.second,
                )
            )
        }
    }

    /** 解析 AI 评估返回的一行 JSON（或宽松文本）；无法解析返回 null。 */
    private fun parseAiEvaluation(raw: String): Pair<Boolean, String?>? {
        val text = raw.trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            val obj = com.aichat.app.domain.card.CardCodec.json.parseToJsonElement(text.substring(start, end + 1))
                as? kotlinx.serialization.json.JsonObject ?: return null
            val correct = (obj["correct"] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: return null
            val reason = (obj["reason"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            correct to reason
        }.getOrNull()
    }

    /** 用户确认心情打卡（记录为本地心情日记）。 */
    fun confirmMood(cardId: String, mood: String, note: String?) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.confirmMoodCheckin(cardId, mood, note))
                .also { _state.update { it.copy(errorMessage = null) } }
        }
    }

    /** 用户确认重要事件（保存为本地记忆；默认不共享给上下文）。 */
    fun confirmEvent(cardId: String, title: String, detail: String, shareable: Boolean) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.confirmEventNote(cardId, title, detail, shareable))
        }
    }

    /** 用户确认待办建议（写入本地待办）。 */
    fun confirmTodo(cardId: String, title: String, notes: String, dueAt: Long?, priority: Int) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.confirmTodoProposal(cardId, title, notes, dueAt, priority))
        }
    }

    /** 用户确认提醒建议（时间必须由用户确认且晚于现在）。 */
    fun confirmReminder(cardId: String, title: String, remindAt: Long?, note: String) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.confirmReminderProposal(cardId, title, remindAt, note))
        }
    }

    /** 忽略提案类卡片（不写业务数据）。 */
    fun dismissProposal(cardId: String) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            handleCardAction(cardRepository.dismissProposal(cardId))
        }
    }

    /**
     * 统一卡片动作结果提示：Invalid/ReadOnly 给出可读原因；Success/AlreadyHandled 无提示。
     */
    private fun handleCardAction(result: com.aichat.app.domain.card.CardActionResult) {
        when (result) {
            is com.aichat.app.domain.card.CardActionResult.Invalid ->
                _state.update { it.copy(errorMessage = result.message) }
            is com.aichat.app.domain.card.CardActionResult.ReadOnly ->
                _state.update { it.copy(errorMessage = result.reason) }
            else -> Unit
        }
    }

    /** 聊天页快捷动作：把提示模板填入输入框（不自动发送，由用户确认后再发送）。 */
    fun applyQuickPrompt(prompt: String) {
        if (prompt.isBlank()) return
        val current = _state.value.input
        val merged = if (current.isBlank()) prompt else "$current\n$prompt"
        _state.update { it.copy(input = merged, errorMessage = null) }
        draftValue = merged
    }

    /** 带「继续哪件事」类型的快捷动作：同时设置本轮 focus，发送完成后清空。 */
    fun applyQuickAction(action: com.aichat.app.domain.role.RoleQuickAction, focus: com.aichat.app.domain.role.RoleFocus? = null) {
        if (action.prompt.isBlank()) return
        val current = _state.value.input
        val merged = if (current.isBlank()) action.prompt else "$current\n${action.prompt}"
        _state.update { it.copy(input = merged, errorMessage = null, currentFocus = focus) }
        draftValue = merged
    }

    /** 「本轮参考」面板：从本次请求中移除一条资料（仅本次生效，不删除原始记录）。 */
    fun excludeReference(id: String) {
        _state.update { it.copy(excludedReferenceIds = it.excludedReferenceIds + id) }
    }

    /** 恢复被移除的参考（新一轮重新取数时也会自动清空）。 */
    fun clearExcludedReferences() {
        _state.update { it.copy(excludedReferenceIds = emptySet()) }
        refreshReferences()
    }

    fun refreshReferences() {
        viewModelScope.launch {
            val refs = runCatching { computeReferences() }.getOrDefault(emptyList())
            _state.update { it.copy(references = refs) }
        }
    }

    /** 主动问候（本地提示）：直接替换输入框为提示文本，由用户修改后发送。 */
    fun applyGreetingPrompt(prompt: String) {
        if (prompt.isBlank()) return
        _state.update { it.copy(input = prompt, errorMessage = null) }
        draftValue = prompt
    }

    // ---- 会话导出（P1-05） ----

    private val _exportResult = MutableStateFlow<Pair<String, String>?>(null)
    /** (建议文件名, 内容)；界面用 SAF 让用户保存。 */
    val exportResult: StateFlow<Pair<String, String>?> = _exportResult.asStateFlow()

    fun consumeExportResult() { _exportResult.value = null }

    fun exportCurrentThread(format: com.aichat.app.domain.export.ChatExporter.Format) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            val entities = chatRepository.listMessageEntities(threadId)
            val exportable = com.aichat.app.domain.export.ChatExporter.exportableMessages(entities)
            val members = if (_state.value.isGroup) {
                _state.value.groupMembers.associate { it.id to it.name }
            } else emptyMap()
            val title = when {
                _state.value.isGroup -> _state.value.groupTitle ?: "群聊"
                _state.value.thread?.isTopic == true -> _state.value.thread?.title ?: "话题"
                else -> _state.value.friend?.name ?: "聊天"
            }
            val userName = userPreferences.currentUserName() ?: "用户"
            val content = com.aichat.app.domain.export.ChatExporter.export(
                format = format,
                title = title,
                friendName = if (_state.value.isGroup) null else _state.value.friend?.name,
                groupMembers = members,
                messages = exportable,
                userName = userName,
            )
            _exportResult.value = com.aichat.app.domain.export.ChatExporter.suggestedFileName(title, format) to content
        }
    }

    // ---- 会话独立背景/强调色（P1-04，null = 跟随全局） ----

    fun setThreadBackground(ref: String?) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            chatRepository.setBackgroundRef(threadId, ref?.takeIf { it.isNotBlank() })
            _state.update { it.copy(thread = it.thread?.copy(backgroundRef = ref?.takeIf { it.isNotBlank() })) }
        }
    }

    fun setThreadAccent(color: Int?) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            chatRepository.setAccentColor(threadId, color)
            _state.update { it.copy(thread = it.thread?.copy(accentColor = color)) }
        }
    }

    // ---- 群聊增强（P2-03） ----

    /** 修改群聊本轮最多回复人数（模型调用预算）；null 表示恢复默认。 */
    fun setGroupMaxReply(limit: Int?) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            val clean = limit?.takeIf { it > 0 }?.coerceAtMost(GroupRepository.MAX_REPLY_LIMIT)
            groupRepository.setMaxReplyPerRound(threadId, clean)
            _state.update {
                it.copy(maxReplyPerRound = clean, thread = it.thread?.copy(maxReplyPerRound = clean))
            }
        }
    }

    /** 用户确认对无效 @ 改为全员回复。 */
    fun sendAsEveryone() {
        val text = _state.value.input.trim()
        if (text.isEmpty() || threadId.isBlank()) return
        val stripped = GroupReplyOrchestrator.stripMentions(text)
        _state.update { it.copy(input = stripped, groupMentionNotice = null) }
        send()
    }

    fun dismissGroupMentionNotice() = _state.update { it.copy(groupMentionNotice = null) }

    /** 停止整轮群聊：取消当前生成任务，未开始的成员由取消逻辑停在原地。 */
    fun stopGroupRound() = stop()

    /** 跳过当前失败/待回答的成员（不再重试），并把剩余队列中下一个成员设为跳过。 */
    fun skipGroupMember(friendId: String) {
        val round = currentRound ?: return
        val updated = GroupRoundTracker.markSkipped(round, friendId)
        currentRound = updated
        _state.update { it.copy(groupRound = updated) }
        // 如果一个消息占位还是 STREAMING，标记为 STOPPED 让界面不再显示「正在输入」。
        val messageId = updated.members.firstOrNull { it.friendId == friendId }?.messageId
        if (messageId != null) {
            viewModelScope.launch {
                runCatching {
                    chatRepository.markStopped(messageId, null, messageDao.findById(messageId)?.content.orEmpty(), null, true)
                }
            }
        }
    }

    /** 单独重试某个失败/跳过成员：只重新请求该成员，不重跑整轮其他成员。 */
    fun retryGroupMember(friendId: String) {
        val round = currentRound ?: return
        if (!GroupRoundTracker.canRetry(round, friendId)) return
        if (_state.value.invalidThread) return
        val requestId = UUID.randomUUID().toString()
        if (!generationManager.tryAcquire(GenerationSnapshot(requestId = requestId, threadId = threadId))) return
        pendingRetryTarget = friendId
        val updated = GroupRoundTracker.prepareRetry(round, friendId, requestId)
        currentRound = updated
        _state.update { it.copy(groupRound = updated, errorMessage = null) }
        launchRequest(requestId) {
            val ok = runSingleGroupMember(friendId, round.userMessageId, requestId)
            ok
        }
    }

    // ---- 请求生命周期 ----

    /**
     * 统一的请求生命周期：占用资格 -> 准备（写用户消息/编辑/重新生成）-> 生成 -> 终态落库 -> 释放占用。
     * 任务跑在应用级作用域，页面销毁不取消；停止通过管理器取消句柄完成。
     */
    private fun launchRequest(requestId: String, prepare: suspend () -> Boolean) {
        _state.update { it.copy(isGenerating = true, errorMessage = null) }
        val job = appScope.launch {
            try {
                if (!prepare()) return@launch
                runGeneration(requestId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = e.message ?: "生成失败") }
            } finally {
                withContext(NonCancellable) {
                    generationManager.release(threadId, requestId)
                    pendingReplyGroupId = null
                    pendingRetryTarget = null
                    _state.update {
                        it.copy(isGenerating = false, streamingMessageId = null, streamingContent = "", streamingReasoning = "")
                    }
                }
            }
        }
        generationManager.attachJob(threadId, requestId, job)
    }

    /** 停止生成：取消应用级任务，底层 OkHttp Call 随之取消；已生成内容由任务收尾落库。 */
    fun stop() {
        if (threadId.isBlank()) return
        generationManager.cancel(threadId)
    }

    private suspend fun runGeneration(requestId: String) {
        val retryTarget = pendingRetryTarget
        if (retryTarget != null) {
            // 单成员重试已在 launchRequest 的 prepare 中完成，这里直接跳过整轮编排。
            return
        }
        if (_state.value.isGroup) generateGroupReplies(requestId) else generatePrivateReply(requestId)
    }

    // ---------- 私聊 ----------

    private suspend fun generatePrivateReply(requestId: String) {
        val friend = _state.value.friend ?: return
        val ready = resolveReady(friend) ?: return
        val thread = chatRepository.thread(threadId)
        val history = chatRepository.contextHistory(threadId, thread?.compressedUpToMessageId, generateContextMessageLimit())
        if (history == null) {
            // 摘要游标失效（旧消息被删/编辑）：作废旧摘要，按无游标重建上下文。
            chatRepository.setSummaryWithCursor(threadId, "", null)
        }
        val cursorForContext = if (history == null) null else thread?.compressedUpToMessageId
        val effectiveHistory = history ?: messageDao.listRecentByThread(threadId, generateContextMessageLimit())
        val lastUserIndex = effectiveHistory.indexOfLast { it.senderType == MessageSender.USER.name }
        if (lastUserIndex < 0) {
            _state.update { it.copy(errorMessage = "没有可回复的用户消息") }
            return
        }
        val lastUser = effectiveHistory[lastUserIndex]
        val config = chatRepository.modelConfig(ready.providerId, ready.model)
        val gate = ModelConfig.visionGate(config)
        val allAttachments = chatRepository.attachmentsFor(effectiveHistory.map { it.id })
        val currentUserAttachments = if (gate.allowsVision()) {
            chatRepository.loadAttachmentBytes(allAttachments[lastUser.id].orEmpty())
        } else emptyList()
        val context = buildPrivateContext(
            friend = friend,
            ready = ready,
            historyBeforeUser = effectiveHistory.subList(0, lastUserIndex),
            userMessage = lastUser.content,
            summary = if (cursorForContext != null) thread?.summary else null,
            summaryCursor = cursorForContext,
            friendMemoryId = friend.id,
            shareMemories = thread?.shareMemories ?: true,
            currentUserAttachments = currentUserAttachments,
            attachmentsByMessage = allAttachments,
            includeHistoryImages = thread?.includeHistoryImages ?: false,
        )
        streamOne(
            requestId = requestId,
            speaker = friend,
            ready = ready,
            messages = context,
            replyGroupId = lastUser.replyGroupId ?: lastUser.id,
        )
        // 本轮请求完成后清空单次 focus 与「本次参考」排除，下一轮重新取数。
        _state.update { it.copy(currentFocus = null, excludedReferenceIds = emptySet()) }
        refreshReferences()
        if (_state.value.errorMessage == null) launchMaintenance(threadId)
    }

    private suspend fun buildPrivateContext(
        friend: Friend,
        ready: ChatRepository.RuntimeResolution.Ready,
        historyBeforeUser: List<com.aichat.app.data.local.MessageEntity>,
        userMessage: String,
        summary: String?,
        summaryCursor: String?,
        friendMemoryId: String,
        shareMemories: Boolean = true,
        currentUserAttachments: List<MessageContentCodec.AttachmentBytes> = emptyList(),
        attachmentsByMessage: Map<String, List<AttachmentEntity>> = emptyMap(),
        includeHistoryImages: Boolean = false,
    ): List<ChatMessage> {
        val config = chatRepository.modelConfig(ready.providerId, ready.model)
        val budget = ModelConfig.requestBudget(config)
        val enabledCapabilities = capabilityRepository.enabledFor(friend.id)
        // 话题可选择不共享好友记忆（仅保留全局记忆）；主私聊默认共享；关闭长期记忆能力后不再注入。
        val memories = if (shareMemories && RoleCapabilityPolicy.canInjectMemories(enabledCapabilities)) {
            recallMemories(friendMemoryId, userMessage, ready)
        } else emptyList()
        val scope = when {
            _state.value.thread?.isTopic == true -> ContextScope.TOPIC
            else -> ContextScope.PRIMARY
        }
        val bundle = roleBundleFor(
            friendId = friend.id,
            enabledCapabilities = enabledCapabilities,
            scope = scope,
            shareMemories = shareMemories,
            includeTime = true,
        )
        val roleContext = RoleContextBuilder.composeBundle(bundle)
        return ContextBuilder.buildPrivate(
            friend = friend,
            history = historyBeforeUser,
            userMessage = userMessage,
            summary = summary,
            memories = memories,
            userName = userPreferences.currentUserName(),
            budgetTokens = budget,
            summaryCursorId = summaryCursor,
            currentUserAttachments = currentUserAttachments,
            historyAttachments = attachmentsByMessage,
            historyImageLoader = imageLoader,
            includeHistoryImages = includeHistoryImages,
            capabilityPrompt = CapabilityPrompt.build(enabledCapabilities),
            roleFactsPrompt = roleContext,
        ).messages
    }

    private suspend fun recallMemories(friendId: String, query: String, ready: ChatRepository.RuntimeResolution.Ready): List<String> {
        val recallBudget = (ModelConfig.requestBudget(chatRepository.modelConfig(ready.providerId, ready.model)) / 6)
            .coerceAtMost(MemoryRecall.DEFAULT_BUDGET_TOKENS)
        return memoryRepository.recall(friendId, query, budgetTokens = recallBudget)
    }

    /**
     * 按范围读取本轮资料包（P6-02）：
     * - 主私聊：事件、今日待办、当前方案、学习进度、老师设置；
     * - 独立话题：开启共享记忆时像主私聊一样读取；关闭时只保留人设与本会话历史（不读事件/方案/待办/进度）；
     * - 群聊：只带当前发言成员自己的能力设置与老师参数，不带私聊事件/待办/进度/方案；
     * - 试聊：不经过这里（角色创建页独立处理）。
     */
    private suspend fun roleBundleFor(
        friendId: String,
        enabledCapabilities: Set<String>,
        scope: ContextScope,
        shareMemories: Boolean,
        includeTime: Boolean,
    ): RoleContextBundle {
        val readsPersonal = scope == ContextScope.PRIMARY || (scope == ContextScope.TOPIC && shareMemories)
        val tutorConfig = if (RoleCapabilityPolicy.canUse(enabledCapabilities, CapabilityIds.STUDY_EXPLAIN)) {
            studyRepository.tutorConfig(friendId)
        } else null
        val events = if (readsPersonal && RoleCapabilityPolicy.canUse(enabledCapabilities, CapabilityIds.COMPANION_IMPORTANT_EVENTS)) {
            companionRepository.shareableEventsForContext(friendId)
        } else emptyList()
        val todos = if (readsPersonal && RoleCapabilityPolicy.canUse(enabledCapabilities, CapabilityIds.LIFE_TODO)) {
            lifeRepository.listTodos(friendId)
        } else emptyList()
        val plan = if (readsPersonal && RoleCapabilityPolicy.canUse(enabledCapabilities, CapabilityIds.LIFE_PLAN)) {
            planRepository.activePlan(friendId)
        } else null
        val attempts = if (readsPersonal && (RoleCapabilityPolicy.canUse(enabledCapabilities, CapabilityIds.STUDY_PROGRESS) ||
                RoleCapabilityPolicy.canUse(enabledCapabilities, CapabilityIds.STUDY_QUIZ))
        ) {
            studyRepository.listAttempts(friendId)
        } else emptyList()
        return RoleContextBundle(
            scope = scope,
            enabledCapabilities = enabledCapabilities,
            tutorConfig = tutorConfig,
            shareableEvents = events,
            activePlan = plan,
            todos = todos,
            studyAttempts = attempts,
            timeText = if (includeTime) LocalTimePrompt.describe() else "",
            excludedIds = _state.value.excludedReferenceIds,
            focus = _state.value.currentFocus,
        )
    }

    /** 计算本轮参考列表（供界面展示与单次移除）；空列表表示没有可带资料。 */
    suspend fun computeReferences(): List<ContextReference> {
        val s = _state.value
        if (s.isGroup) return emptyList()
        val friendId = s.friend?.id ?: return emptyList()
        val enabled = s.enabledCapabilities
        val scope = if (s.thread?.isTopic == true) ContextScope.TOPIC else ContextScope.PRIMARY
        val share = s.thread?.shareMemories ?: true
        val readsPersonal = scope == ContextScope.PRIMARY || (scope == ContextScope.TOPIC && share)
        val refs = mutableListOf<ContextReference>()
        if (readsPersonal) {
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.COMPANION_IMPORTANT_EVENTS)) {
                companionRepository.shareableEventsForContext(friendId)
                    .filter { it.followUp != com.aichat.app.domain.model.EventFollowUp.DROPPED }
                    .forEach { refs += ContextReference(it.id, it.title, it.detail.take(60), "重要事件") }
            }
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.LIFE_PLAN)) {
                planRepository.activePlan(friendId)?.let { refs += ContextReference(it.id, it.title, "v${it.version} ${com.aichat.app.domain.model.PlanState.label(it.state)}", "当前方案") }
            }
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.LIFE_TODO)) {
                lifeRepository.listTodos(friendId).filter { it.status == com.aichat.app.domain.model.TodoStatus.ACTIVE }
                    .take(6).forEach { refs += ContextReference(it.id, it.title, "未完成待办", "待办") }
            }
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.STUDY_PROGRESS) || RoleCapabilityPolicy.canUse(enabled, CapabilityIds.STUDY_QUIZ)) {
                val attempts = studyRepository.listAttempts(friendId)
                val overview = com.aichat.app.domain.role.StudyStats.overview(attempts)
                if (overview.weakTopics.isNotEmpty()) {
                    refs += ContextReference("study:weak", "薄弱点：${overview.weakTopics.joinToString("、").take(30)}", "学习进度", "学习进度")
                }
                attempts.filter { it.correct == null }.take(1).forEach { refs += ContextReference(it.id, "未判定题目：${it.question.take(30)}", "尚未计入正确率", "学习进度") }
            }
        }
        return refs
    }

    // ---------- 群聊 ----------

    private suspend fun generateGroupReplies(requestId: String) {
        val members = _state.value.groupMembers.ifEmpty { groupRepository.members(threadId) }
        if (members.isEmpty()) {
            _state.update { it.copy(errorMessage = "群聊里还没有成员") }
            return
        }
        val lastUser = messageDao.listByThread(threadId).lastOrNull { it.senderType == MessageSender.USER.name }
        if (lastUser == null) {
            _state.update { it.copy(errorMessage = "没有可回复的用户消息") }
            return
        }
        val plan = GroupReplyOrchestrator.planRound(lastUser.content, members, _state.value.maxReplyPerRound)
        if (plan.invalidMention) {
            // 显式 @ 了不存在的成员：不静默触发全员付费请求，提示用户确认。
            _state.update { it.copy(groupMentionNotice = "没有找到被 @ 的成员，已暂不发送。可改为全员回复或修改 @ 对象。") }
            return
        }
        if (plan.truncatedCount > 0) {
            _state.update { it.copy(groupMentionNotice = "本轮还有 ${plan.truncatedCount} 位成员未回复（受每轮最多 ${plan.responders.size} 人限制）") }
        }
        val round = GroupRoundTracker.start(lastUser.id, lastUser.id, plan.responders.map { it.id })
        currentRound = round
        _state.update { it.copy(groupRound = round, groupMentionNotice = if (plan.truncatedCount > 0) it.groupMentionNotice else null, errorMessage = null) }
        val anySuccess = runGroupResponders(plan.responders, requestId)
        if (anySuccess) launchMaintenance(threadId)
    }

    /**
     * 依次让本轮选定的成员发言；每个成员的回复各自成版本组（按发送者+成员），
     * 单个失败/渠道未配置只记录该成员状态，不打断后续成员。
     */
    private suspend fun runGroupResponders(responders: List<Friend>, requestId: String): Boolean {
        val lastUserMessageId = currentRound?.userMessageId
        var anySuccess = false
        for (member in responders) {
            if (!coroutineContext.isActive) break
            val ok = runSingleGroupMember(member.id, lastUserMessageId, requestId)
            if (ok) anySuccess = true
        }
        return anySuccess
    }

    /**
     * 让单个群成员针对当前最新用户消息生成一条回复。
     * 返回是否成功（COMPLETE）；失败时在 groupRound 中记录该成员失败，供「跳过 / 单独重试」使用。
     */
    private suspend fun runSingleGroupMember(
        friendId: String,
        userMessageId: String?,
        requestId: String,
    ): Boolean {
        val members = _state.value.groupMembers.ifEmpty { groupRepository.members(threadId) }
        val member = members.firstOrNull { it.id == friendId }
            ?: _state.value.memberById(friendId)
            ?: chatRepository.friendById(friendId)
        if (member == null) {
            recordMemberFailure(friendId, "成员不存在")
            return false
        }
        val ready = resolveReady(member)
        if (ready == null) {
            val reason = _state.value.errorMessage ?: "无法发言"
            _state.update { it.copy(errorMessage = null) }
            recordMemberFailure(friendId, reason)
            return false
        }
        val thread = chatRepository.thread(threadId)
        val summary = thread?.summary
        val summaryCursor = thread?.compressedUpToMessageId
        val userName = userPreferences.currentUserName()
        val config = chatRepository.modelConfig(ready.providerId, ready.model)
        val gate = ModelConfig.visionGate(config)
        val budget = ModelConfig.requestBudget(config)
        val recallBudget = (budget / 6).coerceAtMost(MemoryRecall.DEFAULT_BUDGET_TOKENS)
        val history = chatRepository.contextHistory(threadId, summaryCursor, generateContextMessageLimit())
            ?: messageDao.listRecentByThread(threadId, generateContextMessageLimit())
        val attachments = chatRepository.attachmentsFor(history.map { it.id })
        // 群聊里只有当前这轮用户消息的图片会被附带（且模型支持视觉时）。
        val currentUser = history.lastOrNull { it.senderType == MessageSender.USER.name }
        val currentUserMessageId = userMessageId ?: currentUser?.id
        val effectiveAttachments = if (gate.allowsVision()) attachments else emptyMap()
        // 群聊各成员按自己的角色能力配置：关闭长期记忆不注入，启用随堂练习才附卡片协议。
        val memberCapabilities = capabilityRepository.enabledFor(member.id)
        // 群聊范围：只带当前发言成员自己的人设与老师参数；不自动带入私聊事件/待办/进度/方案。
        val memberRoleContext = RoleContextBuilder.composeBundle(
            roleBundleFor(
                friendId = member.id,
                enabledCapabilities = memberCapabilities,
                scope = ContextScope.GROUP,
                shareMemories = false,
                includeTime = true,
            )
        )
        val context = GroupPromptBuilder.buildForMember(
            speaker = member,
            members = members,
            history = history,
            summary = summary,
            memories = if (RoleCapabilityPolicy.canInjectMemories(memberCapabilities)) {
                memoryRepository.recall(member.id, currentUser?.content.orEmpty(), budgetTokens = recallBudget)
            } else emptyList(),
            userName = userName,
            budgetTokens = budget,
            summaryCursorId = summaryCursor,
            historyAttachments = effectiveAttachments,
            historyImageLoader = imageLoader,
            includeHistoryImages = thread?.includeHistoryImages ?: false,
            currentImageMessageId = currentUserMessageId,
            capabilityPrompt = CapabilityPrompt.build(memberCapabilities),
            roleFactsPrompt = memberRoleContext,
        )
        val result = streamOne(
            requestId = requestId,
            speaker = member,
            ready = ready,
            messages = context.messages,
            replyGroupId = currentRound?.userMessageId,
        )
        if (result.success) {
            val pendingMessageId = result.messageId
            val updated = GroupRoundTracker.markCompleted(
                currentRound ?: return true,
                friendId,
                messageId = pendingMessageId,
                model = ready.model,
                promptTokens = result.promptTokens,
                completionTokens = result.completionTokens,
            )
            currentRound = updated
            _state.update { it.copy(groupRound = updated) }
        } else {
            recordMemberFailure(friendId, result.error ?: _state.value.errorMessage ?: "生成失败")
        }
        return result.success
    }

    private fun recordMemberFailure(friendId: String, error: String) {
        val round = currentRound ?: return
        val updated = GroupRoundTracker.markFailed(round, friendId, error)
        currentRound = updated
        _state.update { it.copy(groupRound = updated) }
    }

    // ---------- 共用：解析渠道、流式生成一条消息 ----------

    private suspend fun resolveReady(friend: Friend): ChatRepository.RuntimeResolution.Ready? {
        return when (val resolution = chatRepository.resolveRuntime(friend)) {
            is ChatRepository.RuntimeResolution.Error -> {
                _state.update { it.copy(errorMessage = resolution.message) }
                null
            }
            is ChatRepository.RuntimeResolution.Ready -> resolution
        }
    }

    private data class StreamOutcome(
        val success: Boolean,
        val messageId: String? = null,
        val promptTokens: Int? = null,
        val completionTokens: Int? = null,
        val error: String? = null,
    )

    /** 生成一条流式回复；返回是否正常完成及用量。 */
    private suspend fun streamOne(
        requestId: String,
        speaker: Friend,
        ready: ChatRepository.RuntimeResolution.Ready,
        messages: List<ChatMessage>,
        replyGroupId: String? = null,
    ): StreamOutcome {
        // 重新生成时优先使用准备阶段指定的回复组；否则按会话最新用户消息分组。
        val groupId = replyGroupId ?: pendingReplyGroupId.also { pendingReplyGroupId = null }
        val pending = chatRepository.createPendingAssistant(threadId, speaker.id, ready.model, requestId, groupId)
        if (pending == null) {
            _state.update { it.copy(errorMessage = "会话不存在，无法发送消息") }
            return StreamOutcome(success = false, error = "会话不存在")
        }
        val initialSnapshot = GenerationSnapshot(
            requestId = requestId,
            threadId = threadId,
            messageId = pending.id,
            speakerFriendId = speaker.id,
        )
        generationManager.update(initialSnapshot)
        _state.update {
            it.copy(
                errorMessage = null,
                streamingMessageId = pending.id,
                streamingContent = "",
                streamingReasoning = "",
            )
        }
        // 群聊：记录该成员进入「回答中」状态。
        if (_state.value.isGroup) {
            currentRound?.let { round ->
                val updated = GroupRoundTracker.markStreaming(round, speaker.id, pending.id, ready.model)
                currentRound = updated
                _state.update { s -> s.copy(groupRound = updated) }
            }
        }
        val request = ChatRequest(
            model = ready.model,
            messages = messages,
            temperature = speaker.temperature,
            topP = speaker.topP,
            maxTokens = speaker.maxTokens,
        )
        var usage: Pair<Int, Int>? = null
        var finishReason: String? = null
        var failure: String? = null
        // 用 StringBuilder 累积，并按约 50ms 节流刷新到 UI，避免每个 token 都触发一次整列表重组。
        val contentBuf = StringBuilder()
        val reasoningBuf = StringBuilder()
        var lastUiPushNanos = 0L
        var lastCheckpointNanos = 0L
        fun pushStreaming(force: Boolean = false) {
            val now = System.nanoTime()
            if (!force && now - lastUiPushNanos < STREAMING_UI_INTERVAL_NANOS) return
            lastUiPushNanos = now
            val content = contentBuf.toString()
            val reasoning = reasoningBuf.toString()
            // 流式阶段隐藏尚未闭合的卡片代码块，避免原始 JSON 在气泡里闪动；终态由卡片仓库解析并清理。
            val visibleContent = com.aichat.app.domain.card.CardParser.stripBlocks(content)
            generationManager.update(initialSnapshot.copy(content = content, reasoning = reasoning))
            _state.update { s -> s.copy(streamingContent = visibleContent, streamingReasoning = reasoning) }
        }

        var cancelled = false
        var checkpointInFlight = false
        try {
            llmGateway.streamChat(ready.runtime, request).collect { event ->
                when (event) {
                    is StreamEvent.ContentDelta -> {
                        contentBuf.append(event.text)
                        pushStreaming()
                        // 按约 2 秒间隔写检查点，不逐 Token 写库；进程被杀时恢复可保留已生成内容。
                        val now = System.nanoTime()
                        if (!checkpointInFlight && now - lastCheckpointNanos >= STREAMING_CHECKPOINT_INTERVAL_NANOS) {
                            lastCheckpointNanos = now
                            checkpointInFlight = true
                            val snapshotContent = contentBuf.toString()
                            val snapshotReasoning = reasoningBuf.toString().ifEmpty { null }
                            appScope.launch {
                                try {
                                    chatRepository.checkpointStreaming(pending.id, snapshotContent, snapshotReasoning)
                                } finally {
                                    checkpointInFlight = false
                                }
                            }
                        }
                    }
                    is StreamEvent.ReasoningDelta -> {
                        reasoningBuf.append(event.text)
                        pushStreaming()
                    }
                    is StreamEvent.Usage -> usage = event.promptTokens to event.completionTokens
                    is StreamEvent.Done -> if (finishReason == null) finishReason = event.finishReason
                    is StreamEvent.Failed -> failure = event.message
                }
            }
        } catch (e: CancellationException) {
            // 在离开可取消区域之前记录取消事实，NonCancellable 中据此判定用户停止。
            cancelled = true
            throw e
        } catch (e: Exception) {
            // 流中途抛异常（网络中断、解析失败等）也要把消息收尾，避免永久停在 STREAMING。
            failure = e.message ?: "生成中断：${e.javaClass.simpleName}"
        } finally {
            withContext(NonCancellable) {
                pushStreaming(force = true)
                val outcome = ReplyFinalizer.decide(
                    wasCancelled = cancelled,
                    failure = failure,
                    content = contentBuf.toString(),
                    reasoning = reasoningBuf.toString().ifEmpty { null },
                )
                val visible = isThreadVisible()
                when (outcome) {
                    is ReplyOutcome.Stopped -> chatRepository.markStopped(pending.id, requestId, outcome.content, outcome.reasoning, visible)
                    is ReplyOutcome.Failed -> chatRepository.markError(pending.id, requestId, outcome.content, outcome.reasoning, outcome.message, visible)
                    is ReplyOutcome.Complete -> chatRepository.markComplete(
                        pending.id, requestId, outcome.content, outcome.reasoning, finishReason, usage, visible,
                    )
                }
                _state.update {
                    it.copy(
                        streamingMessageId = null,
                        streamingContent = "",
                        streamingReasoning = "",
                        errorMessage = (outcome as? ReplyOutcome.Failed)?.message ?: it.errorMessage,
                    )
                }
                // 回复完成后按角色配置自动朗读；只朗读有实际内容的完整回复（卡片代码块不朗读）。
                if (outcome is ReplyOutcome.Complete && outcome.content.isNotBlank()) {
                    val spokenContent = com.aichat.app.domain.card.CardParser.stripBlocks(outcome.content)
                    if (spokenContent.isBlank()) return@withContext
                    maybeAutoSpeak(
                        Message(
                            id = pending.id, threadId = pending.threadId, senderType = MessageSender.FRIEND,
                            senderFriendId = speaker.id, content = spokenContent,
                            status = MessageStatus.COMPLETE, createdAt = pending.createdAt,
                        )
                    )
                }
            }
        }
        val success = failure == null && !cancelled && !contentBuf.isEmpty()
        return StreamOutcome(
            success = success,
            messageId = pending.id,
            promptTokens = usage?.first,
            completionTokens = usage?.second,
            error = failure ?: if (!success && !cancelled) "模型没有返回内容" else null,
        )
    }

    /**
     * 当前聊天页是否处于前台可见：由页面生命周期写入（见 ChatScreen 的 ON_START/ON_STOP）。
     * 后台时收到的 AI 回复应计入未读。
     */
    @Volatile
    private var visible = false

    fun setVisible(isVisible: Boolean) {
        visible = isVisible
        if (isVisible && threadId.isNotBlank() && !_state.value.invalidThread) {
            viewModelScope.launch {
                chatRepository.markRead(threadId)
                refreshCapabilities()
            }
        }
    }

    /** 从好友编辑页返回后刷新能力开关（私聊与群聊成员），让快捷入口与卡片可操作状态同步。 */
    private suspend fun refreshCapabilities() {
        val groupMembers = _state.value.groupMembers
        if (_state.value.isGroup) {
            if (groupMembers.isNotEmpty()) {
                val map = groupMembers.associate { it.id to capabilityRepository.enabledFor(it.id) }
                _state.update { it.copy(capabilitiesByFriend = map) }
            }
        } else {
            _state.value.friend?.let { friend ->
                val enabled = capabilityRepository.enabledFor(friend.id)
                val prompts = runCatching { companionRepository.greetingPrompts(friend.id).prompts }.getOrDefault(emptyList())
                _state.update { it.copy(enabledCapabilities = enabled, greetingPrompts = prompts) }
            }
            refreshReferences()
        }
    }

    private fun isThreadVisible(): Boolean = visible

    /** 回复完成后的标题/摘要维护放到应用级作用域，不占用生成任务，也不会被下一轮聊天取消。 */
    private fun launchMaintenance(targetThreadId: String) {
        appScope.launch {
            runCatching { maintenanceRepository.afterReply(targetThreadId) }
        }
    }

    override fun onCleared() {
        // 不取消应用级生成任务：返回页面/重建后继续生成，由生成管理器持有。
        observers.forEach { it.cancel() }
        stopSpeaking()
        sttProvider.release()
        // 未发送的图片草稿随页面销毁清理，避免占用私有目录。
        _state.value.pendingAttachments.forEach { attachmentStore.delete(it.filePath) }
        // 未提交的候选 3D 模型文件随页面销毁清理。
        _state.value.pendingRoleModelRef?.let { ref ->
            appScope.launch { runCatching { roleModelRepository.discardIfUnreferenced(ref) } }
        }
        super.onCleared()
    }

    private companion object {
        /** 流式内容刷新到 UI 的最小间隔（约 50ms），防止每个 token 都触发一次整列表重组。 */
        const val STREAMING_UI_INTERVAL_NANOS = 50_000_000L

        /** 流式检查点写库间隔（约 2 秒）：进程被杀后恢复可保留已生成内容，又不逐 Token 写库。 */
        const val STREAMING_CHECKPOINT_INTERVAL_NANOS = 2_000_000_000L

        /** 单条消息最多附带图片数。 */
        const val MAX_PENDING_IMAGES = 4

        /** 上下文组装最多读取最近多少条消息；ContextBuilder 还会再按 token 预算裁剪。 */
        fun generateContextMessageLimit(): Int = 200
    }
}
