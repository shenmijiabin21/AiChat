package com.aichat.app.ui.memories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.MemoryRepository
import com.aichat.app.domain.model.Memory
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
)

@HiltViewModel
class MemoriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryRepository: MemoryRepository,
    private val friendRepository: FriendRepository,
) : ViewModel() {

    private val friendId: String = savedStateHandle.get<String>("friendId").orEmpty()

    private val _state = MutableStateFlow(MemoryUiState(friendId = friendId))
    val state: StateFlow<MemoryUiState> = _state.asStateFlow()

    val memories: StateFlow<List<Memory>> = memoryRepository.memoriesFor(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            friendRepository.get(friendId)?.let { friend ->
                _state.update { it.copy(friendName = friend.name, friendAvatar = friend.avatar) }
            }
        }
    }

    fun onInputChange(value: String) = _state.update { it.copy(input = value) }

    fun add() {
        val text = _state.value.input.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(input = "") }
        viewModelScope.launch {
            memoryRepository.add(friendId, text, MemorySource.MANUAL)
            _state.update { it.copy(message = "已添加记忆") }
        }
    }

    fun startEdit(memory: Memory) = _state.update { it.copy(editingId = memory.id, editingText = memory.content) }
    fun onEditTextChange(value: String) = _state.update { it.copy(editingText = value) }
    fun cancelEdit() = _state.update { it.copy(editingId = null, editingText = "") }

    fun confirmEdit() {
        val s = _state.value
        val id = s.editingId ?: return
        val text = s.editingText.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(editingId = null, editingText = "") }
        viewModelScope.launch {
            val memory = memories.value.firstOrNull { it.id == id }
            memoryRepository.update(id, text, memory?.enabled ?: true)
        }
    }

    fun setEnabled(memory: Memory, enabled: Boolean) = viewModelScope.launch {
        memoryRepository.setEnabled(memory.id, enabled)
    }

    fun delete(memory: Memory) = viewModelScope.launch { memoryRepository.delete(memory.id) }
    fun clearAll(list: List<Memory>) = viewModelScope.launch { memoryRepository.deleteAll(list) }
    fun consumeMessage() = _state.update { it.copy(message = null) }
}
