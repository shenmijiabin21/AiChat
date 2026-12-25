package com.aichat.app.ui.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.BuiltinFriends
import com.aichat.app.data.local.GroupMemberDao
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.GroupRepository
import com.aichat.app.data.repository.MaintenanceRepository
import com.aichat.app.data.repository.MemoryRepository
import com.aichat.app.domain.model.ChatThread
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.MemorySource
import com.aichat.app.domain.model.ThreadType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ThreadItem(
    val thread: ChatThread,
    val friend: Friend?,
    /** 群聊成员（私聊为空）。 */
    val groupMembers: List<Friend> = emptyList(),
) {
    val isGroup: Boolean get() = thread.type == ThreadType.GROUP
    val title: String get() = thread.title?.takeIf { it.isNotBlank() } ?: friend?.name ?: if (isGroup) "群聊" else "聊天"
    val avatar: String get() = if (isGroup) "👥" else friend?.avatar ?: "💬"
}

@HiltViewModel
class MessagesViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    friendRepository: FriendRepository,
    private val groupRepository: GroupRepository,
    private val groupMemberDao: GroupMemberDao,
    private val maintenanceRepository: MaintenanceRepository,
    private val memoryRepository: MemoryRepository,
    private val settingsStore: com.aichat.app.data.datastore.SettingsStore,
) : ViewModel() {

    val items: StateFlow<List<ThreadItem>> =
        combine(chatRepository.threads, friendRepository.friends) { threads, friends ->
            val byId = friends.associateBy { it.id }
            threads.map { thread ->
                ThreadItem(thread, thread.friendId?.let(byId::get))
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 推荐 AI 伙伴：按内置预设顺序展示；预设被删或改名后按好友当前资料展示，未被删除的其它好友补在后面。 */
    val partners: StateFlow<List<Friend>> = friendRepository.friends
        .map { friends ->
            val byId = friends.associateBy { it.id }
            val presetOrdered = BuiltinFriends.presets.mapNotNull { byId[it.id] }
            val presetIds = BuiltinFriends.presets.map { it.id }.toSet()
            (presetOrdered + friends.filter { it.id !in presetIds }).take(MAX_PARTNERS)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val userSettings: StateFlow<com.aichat.app.data.datastore.AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.aichat.app.data.datastore.AppSettings())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun consumeMessage() { _message.value = null }

    fun setPinned(threadId: String, pinned: Boolean) = viewModelScope.launch { chatRepository.setPinned(threadId, pinned) }
    fun setMuted(threadId: String, muted: Boolean) = viewModelScope.launch { chatRepository.setMuted(threadId, muted) }

    /**
     * 仅删除聊天记录：不发起任何模型请求（对应删除对话框的「仅删除」选项）。
     * 群聊与私聊都只清空消息、置空预览与摘要。
     */
    fun clearThreadOnly(threadId: String) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _message.value = null
            val thread = chatRepository.thread(threadId)
            chatRepository.clearThread(threadId)
            _busy.value = false
            _message.value = if (thread?.type == ThreadType.GROUP) "已清空群聊记录" else "已删除聊天记录（未生成记忆）"
        }
    }

    /**
     * 明确授权先提炼记忆再删除（对应删除对话框的「先提炼再删除」选项）：
     * 先调用模型把历史提炼为长期记忆归属该好友，成功后再清空消息；提炼失败时保留记录并报告。
     */
    fun clearThreadWithMemory(threadId: String) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _message.value = null
            val thread = chatRepository.thread(threadId)
            if (thread?.type == ThreadType.GROUP) {
                chatRepository.clearThread(threadId)
                _busy.value = false
                _message.value = "已清空群聊记录（群聊不提炼记忆）"
                return@launch
            }
            val extracted = runCatching {
                maintenanceRepository.extractMemoriesFromThread(threadId, MemorySource.DELETED_CHAT)
            }
            val memoriesCreated = extracted.getOrNull()
            if (memoriesCreated == null) {
                // 模型调用失败：不删除记录，避免用户以为记忆已保存却两者皆失。
                _busy.value = false
                _message.value = "记忆提炼失败（模型调用异常），聊天记录未删除"
                return@launch
            }
            chatRepository.clearThread(threadId)
            _busy.value = false
            _message.value = if (memoriesCreated > 0) {
                "已删除聊天记录，并生成 $memoriesCreated 条记忆（可在好友资料 → 记忆 中管理）"
            } else {
                "已删除聊天记录（模型未提炼出新记忆）"
            }
        }
    }

    /** 删除整个群聊（会话 + 成员关系 + 消息）。 */
    fun deleteGroup(threadId: String) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            groupRepository.deleteGroup(threadId)
            _busy.value = false
            _message.value = "已删除群聊"
        }
    }

    /** 手动压缩：把较早历史压成摘要，减少后续上下文长度。 */
    fun compressThread(threadId: String) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _message.value = null
            val summary = runCatching { maintenanceRepository.compressThread(threadId) }.getOrNull()
            _busy.value = false
            _message.value = if (summary.isNullOrBlank()) {
                "压缩未产生新摘要：消息较少或模型调用失败"
            } else {
                "已把较早的对话压缩为摘要（${summary.length} 字）"
            }
        }
    }

    /** 群聊成员（展示用，按需加载）。 */
    suspend fun loadMembers(threadId: String): List<Friend> = groupRepository.members(threadId)

    private companion object {
        const val MAX_PARTNERS = 6
    }
}
