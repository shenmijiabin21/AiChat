package com.aichat.app.ui.group

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.GroupRepository
import com.aichat.app.domain.model.Friend
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GroupEditUiState(
    val isNew: Boolean = true,
    val threadId: String? = null,
    val title: String = "",
    val allFriends: List<Friend> = emptyList(),
    /** 已选成员，按选择顺序；编辑模式初始为现有成员。 */
    val selectedIds: List<String> = emptyList(),
    val errorMessage: String? = null,
    val finished: Boolean = false,
    val resultThreadId: String? = null,
)

@HiltViewModel
class GroupEditViewModel @Inject constructor(
    private val groupRepository: GroupRepository,
    friendRepository: FriendRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val threadId: String? = savedStateHandle.get<String>("threadId")?.takeIf { it.isNotBlank() && it != "null" }

    private val _state = MutableStateFlow(GroupEditUiState(isNew = threadId == null, threadId = threadId))
    val state: StateFlow<GroupEditUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            friendRepository.friends.collect { friends ->
                _state.update { it.copy(allFriends = friends) }
            }
        }
        if (threadId != null) {
            viewModelScope.launch {
                val detail = groupRepository.detail(threadId)
                if (detail != null) {
                    _state.update {
                        it.copy(
                            title = detail.title,
                            selectedIds = detail.members.map { friend -> friend.id },
                        )
                    }
                }
            }
        }
    }

    fun onTitleChange(value: String) = _state.update { it.copy(title = value) }

    fun toggleMember(friendId: String) = _state.update { s ->
        val next = if (friendId in s.selectedIds) s.selectedIds - friendId else s.selectedIds + friendId
        s.copy(selectedIds = next)
    }

    fun save() {
        val s = _state.value
        if (s.selectedIds.isEmpty()) {
            _state.update { it.copy(errorMessage = "请至少选择一位群成员") }
            return
        }
        viewModelScope.launch {
            runCatching {
                if (s.threadId == null) {
                    val newThreadId = groupRepository.createGroup(s.title, s.selectedIds)
                    _state.update { it.copy(finished = true, resultThreadId = newThreadId, errorMessage = null) }
                } else {
                    if (s.title.isNotBlank()) groupRepository.renameGroup(s.threadId, s.title)
                    groupRepository.setMembers(s.threadId, s.selectedIds)
                    _state.update { it.copy(finished = true, resultThreadId = s.threadId, errorMessage = null) }
                }
            }.onFailure { e ->
                _state.update { it.copy(errorMessage = e.message ?: "保存失败") }
            }
        }
    }
}
