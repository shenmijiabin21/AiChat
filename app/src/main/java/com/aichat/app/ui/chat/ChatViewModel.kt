package com.aichat.app.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.GroupRepository
import com.aichat.app.data.repository.MaintenanceRepository
import com.aichat.app.data.repository.MemoryRepository
import com.aichat.app.di.AppSingleton
import com.aichat.app.di.ApplicationScope
import com.aichat.app.domain.chat.ChatGenerationManager
import com.aichat.app.domain.chat.GenerationSnapshot
import com.aichat.app.domain.chat.ReplyFinalizer
import com.aichat.app.domain.chat.ReplyOutcome
import com.aichat.app.domain.group.GroupReplyOrchestrator
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.ModelConfig
import com.aichat.app.domain.model.StreamEvent
import com.aichat.app.domain.model.ThreadType
import com.aichat.app.domain.prompt.ContextBuilder
import com.aichat.app.domain.prompt.GroupPromptBuilder
import com.aichat.app.domain.prompt.MemoryRecall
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
) {
    /**
     * 界面上展示的消息：只展示活跃版本；把内存中的流式内容覆盖到对应消息上，避免逐 token 写库。
     * 用派生字段在构造时算一次（配合 copy 时传入新值），避免在 getter 里每次重组都重新 map。
     */
    val displayMessages: List<Message> = run {
        val active = if (versionsByGroup.isEmpty()) messages else messages.filter { msg ->
            val key = "${msg.replyGroupId ?: msg.id}:${msg.senderType.name}"
            versionsByGroup[key]?.let { info -> info.activeMessageId == msg.id } ?: true
        }
        if (streamingMessageId == null) active else active.map { msg ->
            if (msg.id == streamingMessageId) {
                msg.copy(content = streamingContent, reasoningContent = streamingReasoning.ifEmpty { null })
            } else msg
        }
    }

    fun memberById(id: String?): Friend? = groupMembers.firstOrNull { it.id == id }
}

/** 一条消息所在版本组的状态（用于左右切换与「x/y」展示）。 */
data class MessageVersionInfo(
    val groupId: String,
    val activeMessageId: String,
    val activeIndex: Int,
    val total: Int,
)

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
    @AppSingleton private val generationManager: ChatGenerationManager,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val entryArg: String = savedStateHandle.get<String>("threadId").orEmpty()
    private val entryMessageId: String? = savedStateHandle.get<String>("messageId")?.takeIf { it.isNotBlank() }
    private var threadId: String = ""
    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private val _scrollTargetMessageId = MutableStateFlow<String?>(null)
    val scrollTargetMessageId: StateFlow<String?> = _scrollTargetMessageId.asStateFlow()

    fun consumeScrollTarget() { _scrollTargetMessageId.value = null }

    /** 页面 ViewModel 被销毁时只取消观察者，不取消已提交到应用级作用域的生成任务。 */
    private val observers = mutableListOf<Job>()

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
                )
            }
            // 草稿内存初值与已保存草稿一致，避免未编辑就清理已有草稿。
            draftValue = thread?.draft.orEmpty()
            lastPersistedDraft = draftValue
            chatRepository.markRead(resolvedThreadId)
            if (isGroup) {
                launch {
                    groupRepository.groupDetail(resolvedThreadId).collect { detail ->
                        if (detail != null) {
                            _state.update { it.copy(groupTitle = detail.title, groupMembers = detail.members) }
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
        }
    }

    /** 计算每个（回复组 + 发送者类型）的活跃版本与序号，供界面左右切换与「x/y」显示。 */
    private fun buildVersions(list: List<Message>): Map<String, MessageVersionInfo> {
        val groups = list.groupBy { "${it.replyGroupId ?: it.id}:${it.senderType.name}" }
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

    fun send() {
        if (_state.value.invalidThread) return
        val editingId = _state.value.editingMessageId
        if (editingId != null) {
            submitEdit(editingId)
            return
        }
        val text = _state.value.input.trim()
        if (text.isEmpty() || threadId.isBlank()) return
        val quoteId = _state.value.replyTo?.id
        val requestId = UUID.randomUUID().toString()
        // 同步原子占用发送资格：快速双击第二次直接返回；清空输入在占用成功之后。
        if (!generationManager.tryAcquire(GenerationSnapshot(requestId = requestId, threadId = threadId))) return
        _state.update { it.copy(input = "", replyTo = null) }
        draftValue = ""
        lastPersistedDraft = ""
        viewModelScope.launch { runCatching { chatRepository.setDraft(threadId, null) } }
        launchRequest(requestId) {
            val appended = chatRepository.appendUserMessage(threadId, text, quoteId)
            if (appended.isFailure) {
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
                    content = message.content,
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

    // ---- 会话导出（P1-05） ----

    private val _exportResult = MutableStateFlow<Pair<String, String>?>(null)
    /** (建议文件名, 内容)；界面用 SAF 让用户保存。 */
    val exportResult: StateFlow<Pair<String, String>?> = _exportResult.asStateFlow()

    fun consumeExportResult() { _exportResult.value = null }

    fun exportCurrentThread(format: com.aichat.app.domain.export.ChatExporter.Format) {
        if (threadId.isBlank()) return
        viewModelScope.launch {
            val thread = chatRepository.thread(threadId) ?: return@launch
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
            val userName = _state.value.let { userPreferences.currentUserName() ?: "用户" }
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
        val context = buildPrivateContext(
            friend = friend,
            ready = ready,
            historyBeforeUser = effectiveHistory.subList(0, lastUserIndex),
            userMessage = lastUser.content,
            summary = if (cursorForContext != null) thread?.summary else null,
            summaryCursor = cursorForContext,
            friendMemoryId = friend.id,
            shareMemories = thread?.shareMemories ?: true,
        )
        streamOne(
            requestId = requestId,
            speaker = friend,
            ready = ready,
            messages = context,
            replyGroupId = lastUser.replyGroupId ?: lastUser.id,
        )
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
    ): List<ChatMessage> {
        val config = chatRepository.modelConfig(ready.providerId, ready.model)
        val budget = ModelConfig.requestBudget(config)
        // 话题可选择不共享好友记忆（仅保留全局记忆）；主私聊默认共享。
        val memories = if (shareMemories) recallMemories(friendMemoryId, userMessage, ready) else emptyList()
        return ContextBuilder.buildPrivate(
            friend = friend,
            history = historyBeforeUser,
            userMessage = userMessage,
            summary = summary,
            memories = memories,
            userName = userPreferences.currentUserName(),
            budgetTokens = budget,
            summaryCursorId = summaryCursor,
        ).messages
    }

    private suspend fun recallMemories(friendId: String, query: String, ready: ChatRepository.RuntimeResolution.Ready): List<String> {
        val recallBudget = (ModelConfig.requestBudget(chatRepository.modelConfig(ready.providerId, ready.model)) / 6)
            .coerceAtMost(MemoryRecall.DEFAULT_BUDGET_TOKENS)
        return memoryRepository.recall(friendId, query, budgetTokens = recallBudget)
    }

    // ---------- 群聊 ----------

    private suspend fun generateGroupReplies(requestId: String) {
        val members = _state.value.groupMembers
        if (members.isEmpty()) {
            _state.update { it.copy(errorMessage = "群聊里还没有成员") }
            return
        }
        val lastUser = messageDao.listByThread(threadId).lastOrNull { it.senderType == MessageSender.USER.name }
        if (lastUser == null) {
            _state.update { it.copy(errorMessage = "没有可回复的用户消息") }
            return
        }
        val responders = GroupReplyOrchestrator.decideResponders(lastUser.content, members)
        if (responders.isEmpty()) return
        val thread = chatRepository.thread(threadId)
        val summary = thread?.summary
        val summaryCursor = thread?.compressedUpToMessageId
        val userName = userPreferences.currentUserName()
        var lastError: String? = null

        for (member in responders) {
            if (!coroutineContext.isActive) break
            val ready = resolveReady(member)
            if (ready == null) {
                // 单个成员渠道/模型未配置：记录错误，继续后面的成员。
                lastError = "成员「${member.name}」无法发言：${_state.value.errorMessage.orEmpty()}"
                _state.update { it.copy(errorMessage = null) }
                continue
            }
            // 每次发言前重读游标之后的历史，让后发言者能看到前面成员的回复；仍排除已摘要覆盖部分。
            val history = chatRepository.contextHistory(threadId, summaryCursor, generateContextMessageLimit())
                ?: messageDao.listRecentByThread(threadId, generateContextMessageLimit())
            val config = chatRepository.modelConfig(ready.providerId, ready.model)
            val budget = ModelConfig.requestBudget(config)
            val recallBudget = (budget / 6).coerceAtMost(MemoryRecall.DEFAULT_BUDGET_TOKENS)
            val context = GroupPromptBuilder.buildForMember(
                speaker = member,
                members = members,
                history = history,
                summary = summary,
                memories = memoryRepository.recall(member.id, lastUser.content, budgetTokens = recallBudget),
                userName = userName,
                budgetTokens = budget,
                summaryCursorId = summaryCursor,
            )
            streamOne(requestId = requestId, speaker = member, ready = ready, messages = context.messages)
            val failure = _state.value.errorMessage
            if (failure != null) {
                // 单个成员失败不打断整轮，继续后面的成员。
                lastError = failure
                _state.update { it.copy(errorMessage = null) }
            }
        }
        if (lastError != null) _state.update { it.copy(errorMessage = lastError) } else launchMaintenance(threadId)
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

    private suspend fun streamOne(
        requestId: String,
        speaker: Friend,
        ready: ChatRepository.RuntimeResolution.Ready,
        messages: List<ChatMessage>,
        replyGroupId: String? = null,
    ) {
        // 重新生成时优先使用准备阶段指定的回复组；否则按会话最新用户消息分组。
        val groupId = replyGroupId ?: pendingReplyGroupId.also { pendingReplyGroupId = null }
        val pending = chatRepository.createPendingAssistant(threadId, speaker.id, ready.model, requestId, groupId)
        if (pending == null) {
            _state.update { it.copy(errorMessage = "会话不存在，无法发送消息") }
            return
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
            generationManager.update(initialSnapshot.copy(content = content, reasoning = reasoning))
            _state.update { s -> s.copy(streamingContent = content, streamingReasoning = reasoning) }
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
            }
        }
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
            viewModelScope.launch { chatRepository.markRead(threadId) }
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
        super.onCleared()
    }

    private companion object {
        /** 流式内容刷新到 UI 的最小间隔（约 50ms），防止每个 token 都触发一次整列表重组。 */
        const val STREAMING_UI_INTERVAL_NANOS = 50_000_000L

        /** 流式检查点写库间隔（约 2 秒）：进程被杀后恢复可保留已生成内容，又不逐 Token 写库。 */
        const val STREAMING_CHECKPOINT_INTERVAL_NANOS = 2_000_000_000L

        /** 上下文组装最多读取最近多少条消息；ContextBuilder 还会再按 token 预算裁剪。 */
        fun generateContextMessageLimit(): Int = 200
    }
}
