package com.aichat.app.ui.companion

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.CompanionRepository
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.RoleCapabilityRepository
import com.aichat.app.domain.model.GreetingPrompts
import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.MoodEntry
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.RoleCapabilityPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CompanionUiState(
    val friendId: String = "",
    val friendName: String = "",
    val friendAvatar: String = "🙂",
    val enabledCapabilities: Set<String> = emptySet(),
    val message: String? = null,
    val greetingInput: String = "",
    val greetingPrompts: List<String> = emptyList(),
)

@HiltViewModel
class CompanionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val companionRepository: CompanionRepository,
    private val friendRepository: FriendRepository,
    private val capabilityRepository: RoleCapabilityRepository,
) : ViewModel() {
    private val friendId: String = savedStateHandle.get<String>("friendId").orEmpty()

    private val _state = MutableStateFlow(CompanionUiState(friendId = friendId))
    val state: StateFlow<CompanionUiState> = _state.asStateFlow()

    val moods: StateFlow<List<MoodEntry>> = companionRepository.observeMoods(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val events: StateFlow<List<ImportantEvent>> = companionRepository.observeEvents(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            friendRepository.get(friendId)?.let { friend ->
                _state.update { it.copy(friendName = friend.name, friendAvatar = friend.avatar) }
            }
            _state.update {
                it.copy(
                    enabledCapabilities = capabilityRepository.enabledFor(friendId),
                    greetingPrompts = companionRepository.greetingPrompts(friendId).prompts,
                )
            }
            capabilityRepository.observeEnabled(friendId).collect { enabled ->
                _state.update { it.copy(enabledCapabilities = enabled) }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    val canUseMood: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.COMPANION_MOOD_JOURNAL)
    val canUseEvents: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.COMPANION_IMPORTANT_EVENTS)
    val canUseGreeting: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.COMPANION_GREETING)

    fun deleteMood(id: String) = viewModelScope.launch {
        companionRepository.deleteMood(id)
        _state.update { it.copy(message = "已删除心情记录") }
    }

    /** 修改已保存的心情（描述与备注）；日期与归属好友不变。 */
    fun updateMood(id: String, mood: String, note: String?) = viewModelScope.launch {
        if (mood.isBlank()) return@launch
        companionRepository.updateMood(id, mood, note)
        _state.update { it.copy(message = "已更新心情记录") }
    }

    fun clearMoods() = viewModelScope.launch {
        companionRepository.deleteAllMoods(friendId)
        _state.update { it.copy(message = "已清空心情记录") }
    }

    fun setEventShareable(event: ImportantEvent, shareable: Boolean) = viewModelScope.launch {
        companionRepository.setEventShareable(event.id, shareable)
        _state.update {
            it.copy(message = if (shareable) "已允许「${event.title}」进入上下文" else "已禁止「${event.title}」进入上下文")
        }
    }

    /** 更新事件的后续结果与跟进状态（已解决 / 稍后再聊 / 不再提起 / 待跟进）。 */
    fun updateEventOutcome(event: ImportantEvent, outcome: String?, followUp: String) = viewModelScope.launch {
        companionRepository.updateEventOutcome(event.id, outcome, followUp)
        _state.update { it.copy(message = if (followUp == com.aichat.app.domain.model.EventFollowUp.DONE) "已记录「${event.title}」的结果" else "已更新跟进状态") }
    }

    fun deleteEvent(id: String) = viewModelScope.launch {
        companionRepository.deleteEvent(id)
        _state.update { it.copy(message = "已删除重要事件") }
    }

    fun clearEvents() = viewModelScope.launch {
        companionRepository.deleteAllEvents(friendId)
        _state.update { it.copy(message = "已清空重要事件") }
    }

    fun onGreetingInputChange(v: String) = _state.update { it.copy(greetingInput = v) }

    fun addGreetingPrompt() {
        val text = _state.value.greetingInput.trim()
        if (text.isEmpty()) return
        val next = (_state.value.greetingPrompts + text).distinct()
        viewModelScope.launch {
            companionRepository.saveGreetingPrompts(friendId, next)
            _state.update { it.copy(greetingInput = "", greetingPrompts = next.take(5), message = "已保存问候提示") }
        }
    }

    fun removeGreetingPrompt(text: String) = viewModelScope.launch {
        val next = _state.value.greetingPrompts.filterNot { it == text }
        companionRepository.saveGreetingPrompts(friendId, next)
        _state.update { it.copy(greetingPrompts = next, message = "已移除问候提示") }
    }
}
