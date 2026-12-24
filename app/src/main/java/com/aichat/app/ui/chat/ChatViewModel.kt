package com.aichat.app.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.MaintenanceRepository
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.StreamEvent
import com.aichat.app.domain.chat.ReplyFinalizer
import com.aichat.app.domain.chat.ReplyOutcome
import com.aichat.app.domain.prompt.ContextBuilder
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
import javax.inject.Inject

data class ChatUiState(
    val threadId: String = "",
    val friend: Friend? = null,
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
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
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
            _state.update { it.copy(threadId = resolvedThreadId, friend = chatRepository.friend(resolvedThreadId)) }
            chatRepository.markRead(resolvedThreadId)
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

    /** 只负责取消生成；停止状态的落库与界面收尾统一在 generateReply 的 finally 里完成。 */
    fun stop() {
        generateJob?.cancel()
    }

    private fun generateReply() {
        val friend = _state.value.friend ?: return
        generateJob?.cancel()
        generateJob = viewModelScope.launch {
            val resolution = chatRepository.resolveRuntime(friend)
            if (resolution is ChatRepository.RuntimeResolution.Error) {
                _state.update { it.copy(isGenerating = false, errorMessage = resolution.message) }
                return@launch
            }
            val ready = resolution as ChatRepository.RuntimeResolution.Ready
            // 只读最近若干条用于上下文组装，避免长会话每次回复都全量读取历史。
            val history = messageDao.listRecentByThread(threadId, generateContextMessageLimit())
            val lastUserIndex = history.indexOfLast { it.senderType == MessageSender.USER.name }
            if (lastUserIndex < 0) {
                _state.update { it.copy(isGenerating = false, errorMessage = "没有可回复的用户消息") }
                return@launch
            }
            val context = ContextBuilder.buildPrivate(
                friend = friend,
                history = history.subList(0, lastUserIndex),
                userMessage = history[lastUserIndex].content,
                summary = chatRepository.summary(threadId),
                memories = memoryRepository.enabledTexts(friend.id),
                userName = userPreferences.currentUserName(),
            )
            val pending = chatRepository.createPendingAssistant(threadId, friend.id, ready.model)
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
                messages = context.messages,
                temperature = friend.temperature,
                topP = friend.topP,
                maxTokens = friend.maxTokens,
            )
            var usage: Pair<Int, Int>? = null
            var finishReason: String? = null
            var failure: String? = null
            // 用 StringBuilder 累积，并按约 50ms 节流刷新到 UI，避免每个 token 都触发一次整列表重组。
            val contentBuf = StringBuilder()
            val reasoningBuf = StringBuilder()
            var lastUiPushNanos = 0L
            fun pushStreaming(force: Boolean = false) {
                val now = System.nanoTime()
                if (!force && now - lastUiPushNanos < STREAMING_UI_INTERVAL_NANOS) return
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
                            isGenerating = false,
                            streamingMessageId = null,
                            streamingContent = "",
                            streamingReasoning = "",
                            errorMessage = (outcome as? ReplyOutcome.Failed)?.message ?: it.errorMessage,
                        )
                    }
                    generateJob = null
                }
            }

            // 聊天收尾：自动标题与摘要，失败不影响会话；被用户停止（取消）时不再触发。
            coroutineContext.ensureActive()
            if (failure == null) {
                runCatching { maintenanceRepository.afterReply(threadId) }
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
