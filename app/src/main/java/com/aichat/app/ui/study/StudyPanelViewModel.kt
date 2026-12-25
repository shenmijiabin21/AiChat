package com.aichat.app.ui.study

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.RoleCapabilityRepository
import com.aichat.app.data.repository.StudyRepository
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.StudyTopic
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.RoleCapabilityPolicy
import com.aichat.app.domain.role.StudyOverview
import com.aichat.app.domain.role.StudyStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StudyUiState(
    val friendId: String = "",
    val friendName: String = "",
    val enabledCapabilities: Set<String> = emptySet(),
    val message: String? = null,
)

data class StudyPanelData(
    val topics: List<StudyTopic> = emptyList(),
    val attempts: List<StudyAttempt> = emptyList(),
    val overview: StudyOverview = StudyStats.overview(emptyList()),
)

@HiltViewModel
class StudyPanelViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val studyRepository: StudyRepository,
    private val friendRepository: FriendRepository,
    private val capabilityRepository: RoleCapabilityRepository,
) : ViewModel() {
    private val friendId: String = savedStateHandle.get<String>("friendId").orEmpty()

    private val _state = MutableStateFlow(StudyUiState(friendId = friendId))
    val state: StateFlow<StudyUiState> = _state.asStateFlow()

    val data: StateFlow<StudyPanelData> = combine(
        studyRepository.observeTopics(friendId),
        studyRepository.observeAttempts(friendId),
    ) { topics, attempts ->
        StudyPanelData(topics = topics, attempts = attempts, overview = StudyStats.overview(attempts))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StudyPanelData())

    init {
        viewModelScope.launch {
            friendRepository.get(friendId)?.let { friend ->
                _state.update { it.copy(friendName = friend.name) }
            }
            capabilityRepository.observeEnabled(friendId).collect { enabled ->
                _state.update { it.copy(enabledCapabilities = enabled) }
            }
        }
    }

    val canUseQuiz: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.STUDY_QUIZ)
    val canUseProgress: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.STUDY_PROGRESS)

    fun consumeMessage() = _state.update { it.copy(message = null) }

    /** 简答题手动修正：只更新该答题记录的判定与来源（MANUAL）。 */
    fun correctAttempt(attempt: StudyAttempt, correct: Boolean) = viewModelScope.launch {
        studyRepository.evaluateAttempt(attempt.id, correct, attempt.userAnswer, source = "MANUAL", explanation = attempt.explanation)
        _state.update { it.copy(message = "已手动修正该题判定") }
    }

    fun deleteTopic(topic: StudyTopic) = viewModelScope.launch {
        studyRepository.deleteTopic(topic.id)
        _state.update { it.copy(message = "已删除主题及其练习记录") }
    }

    fun deleteAttempt(attempt: StudyAttempt) = viewModelScope.launch {
        studyRepository.deleteAttempt(attempt.id)
        _state.update { it.copy(message = "已删除一条练习记录") }
    }

    fun clearAll() = viewModelScope.launch {
        studyRepository.deleteAll(friendId)
        _state.update { it.copy(message = "已清空该好友的学习记录") }
    }
}
