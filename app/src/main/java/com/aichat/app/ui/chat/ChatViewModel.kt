package com.aichat.app.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.GroupRepository
import com.aichat.app.data.repository.MaintenanceRepository
import com.aichat.app.domain.chat.ReplyFinalizer
import com.aichat.app.domain.chat.ReplyOutcome
import com.aichat.app.domain.group.GroupReplyOrchestrator
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.StreamEvent
import com.aichat.app.domain.model.ThreadType
import com.aichat.app.domain.prompt.ContextBuilder
import com.aichat.app.domain.prompt.GroupPromptBuilder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import javax.inject.Inject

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
) {
    /**
     * 界面上展示的消息：把内存中的流式内容覆盖到对应消息上，避免逐 token 写库。
     * 用派生字段在构造时算一次（配合 copy 时传入新值），避免在 getter 里每次重组都重新 map。
     */
    val displayMessages: List<Message> = if (streamingMessageId == null) messages else messages.map { msg ->
        if (msg.id == streamingMessageId) {
            msg.copy(content = streamingContent, reasoningContent = streamingReasoning.ifEmpty { null })
        } else msg
    }

    fun memberById(id: String?): Friend? = groupMembers.firstOrNull { it.id == id }
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    private val groupRepository: GroupRepository,
    private val messageDao: MessageDao,
    private val llmGateway: LlmGateway,
    private val maintenanceRepository: MaintenanceRepository,
    private val userPreferences: com.aichat.app.data.datastore.SettingsStore,
    private val memoryRepository: com.aichat.app.data.repository.MemoryRepository,
) : ViewModel() {

    private val entryArg: String = savedStateHandle.get<String>("threadId").orEmpty()
    private var threadId: String = ""
    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var generateJob: Job? = null

    init {
        viewModelScope.launch {
            val resolvedThreadId = chatRepository.ensureThreadForEntry(entryArg)
            threadId = resolvedThreadId
            val thread = chatRepository.thread(resolvedThreadId)
            val isGroup = thread?.type == ThreadType.GROUP
            _state.update {
                it.copy(
                    threadId = resolvedThreadId,
                    isGroup = isGroup,
                    friend = if (isGroup) null else chatRepository.friend(resolvedThreadId),
                    groupTitle = if (isGroup) thread?.title ?: "群聊" else null,
                )
            }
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
            chatRepository.messages(resolvedThreadId).collect { list ->
                _state.update { it.copy(messages = list) }
            }
        }
    }

    fun onInputChange(value: String) = _state.update { it.copy(input = value) }

    fun send() {
        if (_state.value.isGenerating) return
        val editingId = _state.value.editingMessageId
        if (editingId != null) {
            submitEdit(editingId)
            return
        }
        val text = _state.value.input.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(input = "") }
        viewModelScope.launch {
            chatRepository.appendUserMessage(threadId, text)
            generateReply()
        }
    }

    fun startEdit(message: Message) {
        if (message.senderType != MessageSender.USER || _state.value.isGenerating) return
        _state.update { it.copy(editingMessageId = message.id, input = message.content) }
    }

    fun cancelEdit() = _state.update { it.copy(editingMessageId = null, input = "") }

    private fun submitEdit(messageId: String) {
        val text = _state.value.input.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(input = "", editingMessageId = null) }
        viewModelScope.launch {
            chatRepository.updateUserMessage(messageId, text)
            val all = chatRepository.listMessages(threadId)
            val index = all.indexOfFirst { it.id == messageId }
            if (index >= 0) all.drop(index + 1).forEach { chatRepository.deleteMessage(it.id, threadId) }
            generateReply()
        }
    }

    /** 重新生成最后一条用户消息的回复：删除其后的所有消息后重新请求。 */
    fun regenerate() {
        if (_state.value.isGenerating) return
        viewModelScope.launch {
            val messages = chatRepository.listMessages(threadId)
            val lastUserIndex = messages.indexOfLast { it.senderType == MessageSender.USER }
            if (lastUserIndex < 0) return@launch
            messages.drop(lastUserIndex + 1).forEach { chatRepository.deleteMessage(it.id, threadId) }
            generateReply()
        }
    }

    /** 只负责取消生成；停止状态的落库与界面收尾统一在各 generate 的 finally 里完成。 */
    fun stop() {
        generateJob?.cancel()
    }

    private fun generateReply() {
        generateJob?.cancel()
        generateJob = viewModelScope.launch {
            try {
                if (_state.value.isGroup) generateGroupReplies() else generatePrivateReply()
            } finally {
                // 异常/取消路径也不应让界面卡在「生成中」。
                _state.update { it.copy(isGenerating = false) }
            }
        }
    }

    // ---------- 私聊 ----------

    private suspend fun generatePrivateReply() {
        val friend = _state.value.friend ?: return
        val ready = resolveReady(friend) ?: return
        // 只读最近若干条用于上下文组装，避免长会话每次回复都全量读取历史。
        val history = messageDao.listRecentByThread(threadId, generateContextMessageLimit())
        val lastUserIndex = history.indexOfLast { it.senderType == MessageSender.USER.name }
        if (lastUserIndex < 0) {
            _state.update { it.copy(isGenerating = false, errorMessage = "没有可回复的用户消息") }
            return
        }
        val context = ContextBuilder.buildPrivate(
            friend = friend,
            history = history.subList(0, lastUserIndex),
            userMessage = history[lastUserIndex].content,
            summary = chatRepository.summary(threadId),
            memories = memoryRepository.enabledTexts(friend.id),
            userName = userPreferences.currentUserName(),
        )
        _state.update { it.copy(isGenerating = true, errorMessage = null) }
        streamOne(
            speaker = friend,
            ready = ready,
            messages = context.messages,
        )
        _state.update { it.copy(isGenerating = false) }
        val failure = _state.value.errorMessage
        coroutineContext.ensureActive()
        if (failure == null) {
            runCatching { maintenanceRepository.afterReply(threadId) }
        }
    }

    // ---------- 群聊 ----------

    private suspend fun generateGroupReplies() {
        val members = _state.value.groupMembers
        if (members.isEmpty()) {
            _state.update { it.copy(isGenerating = false, errorMessage = "群聊里还没有成员") }
            return
        }
        val lastUser = messageDao.listByThread(threadId).lastOrNull { it.senderType == MessageSender.USER.name }
        if (lastUser == null) {
            _state.update { it.copy(isGenerating = false, errorMessage = "没有可回复的用户消息") }
            return
        }
        val responders = GroupReplyOrchestrator.decideResponders(lastUser.content, members)
        if (responders.isEmpty()) {
            _state.update { it.copy(isGenerating = false) }
            return
        }
        // 群聊整轮期间保持 isGenerating，成员之间连续流式，不闪烁。
        _state.update { it.copy(isGenerating = true, errorMessage = null) }
        val summary = chatRepository.summary(threadId)
        val userName = userPreferences.currentUserName()
        var lastError: String? = null

        for (member in responders) {
            coroutineContext.ensureActive()
            val ready = resolveReady(member)
            if (ready == null) {
                // 单个成员渠道/模型未配置：记录错误，继续后面的成员。
                lastError = "成员「${member.name}」无法发言：${_state.value.errorMessage.orEmpty()}"
                continue
            }
            // 每次发言前重读历史，让后发言者能看到前面成员的回复。
            val history = messageDao.listRecentByThread(threadId, generateContextMessageLimit())
            val context = GroupPromptBuilder.buildForMember(
                speaker = member,
                members = members,
                history = history,
                summary = summary,
                memories = memoryRepository.enabledTexts(member.id),
                userName = userName,
            )
            streamOne(speaker = member, ready = ready, messages = context.messages)
            val failure = _state.value.errorMessage
            if (failure != null) {
                // 单个成员失败不打断整轮，继续后面的成员。
                lastError = failure
                _state.update { it.copy(errorMessage = null) }
            }
        }
        coroutineContext.ensureActive()
        _state.update { it.copy(isGenerating = false, errorMessage = lastError) }
        if (lastError == null) {
            runCatching { maintenanceRepository.afterReply(threadId) }
        }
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
        speaker: Friend,
        ready: ChatRepository.RuntimeResolution.Ready,
        messages: List<com.aichat.app.domain.model.ChatMessage>,
    ) {
        val pending = chatRepository.createPendingAssistant(threadId, speaker.id, ready.model)
        _state.update {
            it.copy(
                isGenerating = true,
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
        fun pushStreaming() {
            val now = System.nanoTime()
            if (now - lastUiPushNanos < STREAMING_UI_INTERVAL_NANOS) return
            lastUiPushNanos = now
            val content = contentBuf.toString()
            val reasoning = reasoningBuf.toString()
            _state.update { it.copy(streamingContent = content, streamingReasoning = reasoning) }
        }

        try {
            llmGateway.streamChat(ready.runtime, request).collect { event ->
                when (event) {
                    is StreamEvent.ContentDelta -> {
                        contentBuf.append(event.text)
                        pushStreaming()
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
            throw e
        } catch (e: Exception) {
            // 流中途抛异常（网络中断、解析失败等）也要把消息收尾，避免永久停在 STREAMING。
            failure = e.message ?: "生成中断：${e.javaClass.simpleName}"
        } finally {
            withContext(NonCancellable) {
                // NonCancellable 下 isActive 恒为 true，用父 Job 的取消状态判断是否被用户停止。
                val cancelled = currentCoroutineContext()[Job]?.let { !it.isActive } ?: false
                val outcome = ReplyFinalizer.decide(
                    wasCancelled = cancelled,
                    failure = failure,
                    content = contentBuf.toString(),
                    reasoning = reasoningBuf.toString().ifEmpty { null },
                )
                when (outcome) {
                    is ReplyOutcome.Stopped -> chatRepository.markStopped(pending.id, outcome.content, outcome.reasoning)
                    is ReplyOutcome.Failed -> chatRepository.markError(pending.id, outcome.content, outcome.reasoning, outcome.message)
                    is ReplyOutcome.Complete -> chatRepository.markComplete(pending.id, outcome.content, outcome.reasoning, finishReason, usage)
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

    override fun onCleared() {
        generateJob?.cancel()
        super.onCleared()
    }

    private companion object {
        /** 流式内容刷新到 UI 的最小间隔（约 50ms），防止每个 token 都触发一次整列表重组。 */
        const val STREAMING_UI_INTERVAL_NANOS = 50_000_000L

        /** 上下文组装最多读取最近多少条消息；ContextBuilder 还会再按 token 预算裁剪。 */
        fun generateContextMessageLimit(): Int = 200
    }
}
