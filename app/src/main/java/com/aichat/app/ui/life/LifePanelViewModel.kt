package com.aichat.app.ui.life

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.LifeRepository
import com.aichat.app.data.repository.PlanRepository
import com.aichat.app.data.repository.RoleCapabilityRepository
import com.aichat.app.domain.model.PlanItem
import com.aichat.app.domain.model.PlanState
import com.aichat.app.domain.model.Reminder
import com.aichat.app.domain.model.ReminderStatus
import com.aichat.app.domain.model.TodoItem
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.ReminderTime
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

data class LifeUiState(
    val friendId: String = "",
    val friendName: String = "",
    val enabledCapabilities: Set<String> = emptySet(),
    val message: String? = null,
    /** 新增待办输入。 */
    val newTodoTitle: String = "",
    val newTodoNotes: String = "",
    /** 新增/编辑提醒输入（本地时间文本 yyyy-MM-dd HH:mm）。 */
    val reminderTitle: String = "",
    val reminderNote: String = "",
    val reminderTimeInput: String = "",
    /** 新增/编辑方案输入。 */
    val planTitle: String = "",
    val planConstraints: String = "",
    val planContent: String = "",
)

@HiltViewModel
class LifePanelViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val lifeRepository: LifeRepository,
    private val friendRepository: FriendRepository,
    private val capabilityRepository: RoleCapabilityRepository,
    private val planRepository: PlanRepository,
) : ViewModel() {
    private val friendId: String = savedStateHandle.get<String>("friendId").orEmpty()

    private val _state = MutableStateFlow(LifeUiState(friendId = friendId))
    val state: StateFlow<LifeUiState> = _state.asStateFlow()

    val todos: StateFlow<List<TodoItem>> = lifeRepository.observeTodos(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reminders: StateFlow<List<Reminder>> = lifeRepository.observeReminders(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val plans: StateFlow<List<PlanItem>> = planRepository.observePlans(friendId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    val canUseTodo: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.LIFE_TODO)
    val canUseReminder: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.LIFE_REMINDER)
    val canUsePlan: Boolean get() = RoleCapabilityPolicy.canUse(_state.value.enabledCapabilities, CapabilityIds.LIFE_PLAN)

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun onNewTodoTitleChange(v: String) = _state.update { it.copy(newTodoTitle = v) }
    fun onNewTodoNotesChange(v: String) = _state.update { it.copy(newTodoNotes = v) }
    fun onReminderTitleChange(v: String) = _state.update { it.copy(reminderTitle = v) }
    fun onReminderNoteChange(v: String) = _state.update { it.copy(reminderNote = v) }
    fun onReminderTimeChange(v: String) = _state.update { it.copy(reminderTimeInput = v) }
    fun onPlanTitleChange(v: String) = _state.update { it.copy(planTitle = v) }
    fun onPlanConstraintsChange(v: String) = _state.update { it.copy(planConstraints = v) }
    fun onPlanContentChange(v: String) = _state.update { it.copy(planContent = v) }

    fun addPlan() {
        val s = _state.value
        if (s.planTitle.isBlank()) {
            _state.update { it.copy(message = "请填写方案标题") }
            return
        }
        viewModelScope.launch {
            planRepository.createPlan(friendId, s.planTitle, s.planConstraints, s.planContent, PlanState.DRAFT)
            _state.update { it.copy(planTitle = "", planConstraints = "", planContent = "", message = "已保存方案草稿") }
        }
    }

    fun confirmPlan(plan: PlanItem) = viewModelScope.launch {
        planRepository.confirmPlan(plan.id)
        _state.update { it.copy(message = "已确认方案「${plan.title}」为当前有效版本") }
    }

    fun reopenPlan(plan: PlanItem) = viewModelScope.launch {
        planRepository.reopenDraft(plan.id)
        _state.update { it.copy(message = "已转为草稿，可继续修改") }
    }

    fun updatePlan(plan: PlanItem, title: String, constraints: String, content: String, changeNote: String) =
        viewModelScope.launch {
            planRepository.updatePlan(plan.id, title, constraints, content, changeNote.ifBlank { "修改方案" })
            _state.update { it.copy(message = "已保存为新版本（保留变更记录）") }
        }

    fun deletePlan(plan: PlanItem) = viewModelScope.launch {
        planRepository.deletePlan(plan.id)
        _state.update { it.copy(message = "已删除方案") }
    }

    fun addTodo() {
        val s = _state.value
        if (s.newTodoTitle.isBlank()) return
        viewModelScope.launch {
            lifeRepository.createTodo(friendId, s.newTodoTitle, s.newTodoNotes)
            _state.update { it.copy(newTodoTitle = "", newTodoNotes = "", message = "已创建待办") }
        }
    }

    fun setTodoDone(todo: TodoItem, done: Boolean) = viewModelScope.launch {
        lifeRepository.setTodoDone(todo.id, done)
    }

    fun archiveTodo(todo: TodoItem) = viewModelScope.launch {
        lifeRepository.archiveTodo(todo.id)
        _state.update { it.copy(message = "已归档待办") }
    }

    fun unarchiveTodo(todo: TodoItem) = viewModelScope.launch { lifeRepository.unarchiveTodo(todo.id) }

    fun deleteTodo(todo: TodoItem) = viewModelScope.launch {
        lifeRepository.deleteTodo(todo.id)
        _state.update { it.copy(message = "已删除待办") }
    }

    /** 新建提醒：时间按用户本地时区解释，必须晚于现在。 */
    fun addReminder() {
        val s = _state.value
        if (s.reminderTitle.isBlank()) {
            _state.update { it.copy(message = "请填写提醒内容") }
            return
        }
        val now = System.currentTimeMillis()
        when (val parsed = ReminderTime.parseUserTime(s.reminderTimeInput, now)) {
            is com.aichat.app.domain.role.ParsedTime.Ok -> viewModelScope.launch {
                runCatching { lifeRepository.createReminder(friendId, s.reminderTitle, parsed.at, s.reminderNote) }
                    .onSuccess {
                        _state.update { it.copy(reminderTitle = "", reminderNote = "", reminderTimeInput = "", message = "已创建本地提醒（系统可能延迟，非精确闹钟）") }
                    }
                    .onFailure { e -> _state.update { it.copy(message = e.message ?: "创建提醒失败") } }
            }
            is com.aichat.app.domain.role.ParsedTime.Error -> _state.update { it.copy(message = parsed.message) }
        }
    }

    fun cancelReminder(reminder: Reminder) = viewModelScope.launch {
        lifeRepository.cancelReminder(reminder.id)
        _state.update { it.copy(message = "已取消提醒并取消排程") }
    }

    fun markReminderDone(reminder: Reminder) = viewModelScope.launch {
        lifeRepository.markReminderDone(reminder.id)
        _state.update { it.copy(message = "已标记完成") }
    }

    fun deleteReminder(reminder: Reminder) = viewModelScope.launch {
        lifeRepository.deleteReminder(reminder.id)
        _state.update { it.copy(message = "已删除提醒并取消排程") }
    }
}
