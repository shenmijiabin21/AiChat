package com.aichat.app.ui.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
) : ViewModel() {

    val items: StateFlow<List<ThreadItem>> =
        combine(chatRepository.threads, friendRepository.friends) { threads, friends ->
            val byId = friends.associateBy { it.id }
            threads.map { thread ->
                ThreadItem(thread, thread.friendId?.let(byId::get))
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun consumeMessage() { _message.value = null }

    fun setPinned(threadId: String, pinned: Boolean) = viewModelScope.launch { chatRepository.setPinned(threadId, pinned) }
    fun setMuted(threadId: String, muted: Boolean) = viewModelScope.launch { chatRepository.setMuted(threadId, muted) }

    /**
     * 删除聊天记录：私聊把历史提炼为长期记忆（归属该好友），再清空消息；群聊直接清空。
     * 记忆生成失败不影响删除，但会在提示里说明。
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
                _message.value = "已清空群聊记录"
                return@launch
            }
            val memoriesCreated = runCatching {
                maintenanceRepository.extractMemoriesFromThread(threadId, MemorySource.DELETED_CHAT)
            }.getOrElse { 0 }
            chatRepository.clearThread(threadId)
            _busy.value = false
            _message.value = if (memoriesCreated > 0) {
                "已删除聊天记录，并生成 $memoriesCreated 条记忆（可在好友资料 → 记忆 中管理）"
            } else {
                "已删除聊天记录（没有可提炼的新记忆）"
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
}
