package com.aichat.app.ui.memories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.MemoryRepository
import com.aichat.app.domain.model.Memory
import com.aichat.app.domain.model.MemoryScope
import com.aichat.app.domain.model.MemorySource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MemoryUiState(
    val friendId: String = "",
    val friendName: String = "",
    val friendAvatar: String = "🙂",
    val input: String = "",
    val editingId: String? = null,
    val editingText: String = "",
    val message: String? = null,
    /** 添加/编辑时的重要度（1-5）。 */
    val editingImportance: Int = 3,
    /** true = 全局记忆（所有好友共享）；false = 好友独立记忆。 */
    val showGlobal: Boolean = false,
    /** 最近一次上下文召回实际命中的记忆（用于「本轮实际命中的记忆」展示）。 */
    val recentRecalled: List<Memory> = emptyList(),
)

@HiltViewModel
class MemoriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryRepository: MemoryRepository,
    private val friendRepository: FriendRepository,
) : ViewModel() {

    private val friendId: String = savedStateHandle.get<String>("friendId").orEmpty()
    private val globalOnly: Boolean = friendId == GLOBAL_ROUTE

    private val _state = MutableStateFlow(MemoryUiState(friendId = friendId, showGlobal = globalOnly))
    val state: StateFlow<MemoryUiState> = _state.asStateFlow()

    val memories: StateFlow<List<Memory>> = memoryRepository.memoriesFor(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val globalMemories: StateFlow<List<Memory>> = memoryRepository.globalMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (!globalOnly) {
            viewModelScope.launch {
                friendRepository.get(friendId)?.let { friend ->
                    _state.update { it.copy(friendName = friend.name, friendAvatar = friend.avatar) }
                }
            }
        }
    }

    fun setShowGlobal(global: Boolean) {
        if (globalOnly) return
        _state.update { it.copy(showGlobal = global, input = "", editingId = null) }
    }

    fun onInputChange(value: String) = _state.update { it.copy(input = value) }

    fun onImportanceChange(value: Int) = _state.update { it.copy(editingImportance = value.coerceIn(1, 5)) }

    fun add() {
        val s = _state.value
        val text = s.input.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(input = "") }
        viewModelScope.launch {
            val scope = if (s.showGlobal) MemoryScope.GLOBAL else MemoryScope.FRIEND
            // 全局记忆统一挂在固定 friendId 下（GLOBAL_FRIEND_ID），不出现在任何好友的独立记忆里。
            val targetFriendId = if (s.showGlobal) GLOBAL_FRIEND_ID else friendId
            memoryRepository.add(targetFriendId, text, MemorySource.MANUAL, s.editingImportance, scope)
            _state.update { it.copy(message = if (scope == MemoryScope.GLOBAL) "已添加全局记忆" else "已添加记忆") }
        }
    }

    fun startEdit(memory: Memory) = _state.update {
        it.copy(editingId = memory.id, editingText = memory.content, editingImportance = memory.importance)
    }
    fun onEditTextChange(value: String) = _state.update { it.copy(editingText = value) }
    fun cancelEdit() = _state.update { it.copy(editingId = null, editingText = "") }

    fun confirmEdit() {
        val s = _state.value
        val id = s.editingId ?: return
        val text = s.editingText.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(editingId = null, editingText = "") }
        viewModelScope.launch {
            val memory = (memories.value + globalMemories.value).firstOrNull { it.id == id }
            memoryRepository.update(id, text, memory?.enabled ?: true, s.editingImportance)
        }
    }

    fun setEnabled(memory: Memory, enabled: Boolean) = viewModelScope.launch {
        memoryRepository.setEnabled(memory.id, enabled)
    }

    fun setImportance(memory: Memory, importance: Int) = viewModelScope.launch {
        memoryRepository.setImportance(memory.id, importance)
    }

    /** 用上一条用户输入做一次召回预览，展示本轮实际会被注入的记忆。 */
    fun previewRecall(query: String) {
        if (friendId.isEmpty() || query.isBlank()) {
            _state.update { it.copy(recentRecalled = emptyList()) }
            return
        }
        viewModelScope.launch {
            val hits = memoryRepository.recallEntities(friendId, query)
            _state.update { it.copy(recentRecalled = hits) }
        }
    }

    fun delete(memory: Memory) = viewModelScope.launch { memoryRepository.delete(memory.id) }
    fun clearAll(list: List<Memory>) = viewModelScope.launch { memoryRepository.deleteAll(list) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    companion object {
        const val GLOBAL_ROUTE = "global"
        const val GLOBAL_FRIEND_ID = "__global__"
    }
}
