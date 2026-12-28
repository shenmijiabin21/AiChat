package com.aichat.app.ui.life

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.domain.model.Reminder
import com.aichat.app.domain.model.ReminderStatus
import com.aichat.app.domain.model.TodoItem
import com.aichat.app.domain.model.TodoStatus
import com.aichat.app.domain.role.ReminderTime
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.components.RoleTabs
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors

/** 生活计划面板（生活管家）：本地待办与提醒，离线可查看/编辑；提醒为本地非精确调度。 */
@Composable
fun LifePanelScreen(
    onBack: () -> Unit,
    viewModel: LifePanelViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val todos by viewModel.todos.collectAsState()
    val reminders by viewModel.reminders.collectAsState()
    val plans by viewModel.plans.collectAsState()
    val style = LocalGlassStyle.current
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var notificationGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationGranted = granted
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        GlassNavBar(title = "${state.friendName.ifBlank { "管家" }} · 生活计划", onBack = onBack)
        RoleTabs(
            sections = listOf("待办" to todos.size, "提醒" to reminders.size, "方案" to plans.size),
            selected = tab,
            onSelect = { tab = it },
        )
        state.message?.let { text ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.bodySmall, color = style.textPrimary, modifier = Modifier.weight(1f))
                TextButton(onClick = viewModel::consumeMessage) { Text("知道了") }
            }
        }
        if (!viewModel.canUseTodo && !viewModel.canUseReminder) {
            Text(
                "当前好友未启用「待办清单」或「本地提醒」能力；已保存的数据仍可离线查看和编辑。",
                style = MaterialTheme.typography.bodySmall,
                color = style.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    .glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
        if (tab == 0) {
            TodoTab(
                state = state,
                todos = todos,
                canUse = viewModel.canUseTodo,
                onTitleChange = viewModel::onNewTodoTitleChange,
                onNotesChange = viewModel::onNewTodoNotesChange,
                onAdd = viewModel::addTodo,
                onSetDone = viewModel::setTodoDone,
                onArchive = viewModel::archiveTodo,
                onUnarchive = viewModel::unarchiveTodo,
                onDelete = viewModel::deleteTodo,
            )
        } else if (tab == 1) {
            ReminderTab(
                state = state,
                reminders = reminders,
                canUse = viewModel.canUseReminder,
                notificationGranted = notificationGranted,
                onRequestNotification = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        notificationGranted = true
                    }
                },
                onTitleChange = viewModel::onReminderTitleChange,
                onTimeChange = viewModel::onReminderTimeChange,
                onNoteChange = viewModel::onReminderNoteChange,
                onAdd = viewModel::addReminder,
                onCancel = viewModel::cancelReminder,
                onDone = viewModel::markReminderDone,
                onDelete = viewModel::deleteReminder,
            )
        } else {
            PlanTab(
                state = state,
                plans = plans,
                canUse = viewModel.canUsePlan,
                onTitleChange = viewModel::onPlanTitleChange,
                onConstraintsChange = viewModel::onPlanConstraintsChange,
                onContentChange = viewModel::onPlanContentChange,
                onAdd = viewModel::addPlan,
                onConfirm = viewModel::confirmPlan,
                onReopen = viewModel::reopenPlan,
                onUpdate = viewModel::updatePlan,
                onDelete = viewModel::deletePlan,
            )
        }
    }
}

@Composable
private fun TodoTab(
    state: LifeUiState,
    todos: List<TodoItem>,
    canUse: Boolean,
    onTitleChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onAdd: () -> Unit,
    onSetDone: (TodoItem, Boolean) -> Unit,
    onArchive: (TodoItem) -> Unit,
    onUnarchive: (TodoItem) -> Unit,
    onDelete: (TodoItem) -> Unit,
) {
    val style = LocalGlassStyle.current
    Column(Modifier.fillMaxSize()) {
        if (canUse) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.newTodoTitle,
                    onValueChange = onTitleChange,
                    placeholder = { Text("添加待办，如：整理资料") },
                    modifier = Modifier.weight(1f),
                    colors = glassTextFieldColors(),
                    maxLines = 2,
                )
                Button(onClick = onAdd, enabled = state.newTodoTitle.isNotBlank()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("添加")
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = 6.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (todos.isEmpty()) {
                item {
                    Text(
                        if (canUse) "还没有待办。可以在聊天中让管家发待办建议卡片，确认后在此创建；也可以直接在上方添加。"
                        else "还没有待办。",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.textSecondary,
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            } else {
                items(todos, key = { it.id }) { todo ->
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(start = 4.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = todo.status == TodoStatus.DONE,
                            onCheckedChange = { onSetDone(todo, it) },
                            enabled = !todo.isArchived,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                todo.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (todo.isArchived) style.textSecondary else style.textPrimary,
                                textDecoration = if (todo.status == TodoStatus.DONE) TextDecoration.LineThrough else TextDecoration.None,
                            )
                            if (todo.notes.isNotBlank()) Text(todo.notes, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                            val meta = buildString {
                                append(if (todo.status == TodoStatus.DONE) "已完成" else if (todo.isArchived) "已归档" else "未完成")
                                todo.dueAt?.let { append(" · 到期 ${ReminderTime.display(it)}") }
                                if (todo.priority == 1) append(" · 高优先级")
                            }
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                        }
                        if (todo.status == TodoStatus.ACTIVE) {
                            Text(
                                "归档",
                                style = MaterialTheme.typography.labelSmall,
                                color = style.textSecondary,
                                modifier = Modifier.clickable { onArchive(todo) }.padding(horizontal = 6.dp, vertical = 6.dp),
                            )
                        } else if (todo.isArchived) {
                            Text(
                                "恢复",
                                style = MaterialTheme.typography.labelSmall,
                                color = style.accent,
                                modifier = Modifier.clickable { onUnarchive(todo) }.padding(horizontal = 6.dp, vertical = 6.dp),
                            )
                        }
                        IconButton(onClick = { onDelete(todo) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除待办", tint = style.danger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderTab(
    state: LifeUiState,
    reminders: List<Reminder>,
    canUse: Boolean,
    notificationGranted: Boolean,
    onRequestNotification: () -> Unit,
    onTitleChange: (String) -> Unit,
    onTimeChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onAdd: () -> Unit,
    onCancel: (Reminder) -> Unit,
    onDone: (Reminder) -> Unit,
    onDelete: (Reminder) -> Unit,
) {
    val style = LocalGlassStyle.current
    Column(Modifier.fillMaxSize()) {
        Text(
            "本地提醒为非精确调度（系统可能延迟，受省电/后台策略影响），只发本地通知，不会触发模型请求。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                .glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
        if (!notificationGranted) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "尚未授予通知权限：提醒仍会保存在本地，但到点可能看不到系统通知。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.danger,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRequestNotification) { Text("授权通知") }
            }
        }
        if (canUse) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = state.reminderTitle,
                    onValueChange = onTitleChange,
                    placeholder = { Text("提醒内容，如：喝水/交作业") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.reminderTimeInput,
                        onValueChange = onTimeChange,
                        placeholder = { Text("2026-12-31 09:00") },
                        label = { Text("提醒时间（本地时区）") },
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                        singleLine = true,
                    )
                    Button(onClick = onAdd, enabled = state.reminderTitle.isNotBlank() && state.reminderTimeInput.isNotBlank()) {
                        Text("创建")
                    }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = 6.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (reminders.isEmpty()) {
                item {
                    Text(
                        if (canUse) "还没有提醒。可以在聊天中让管家发提醒建议卡片，确认时间后创建；也可以直接在上方添加。"
                        else "还没有提醒。",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.textSecondary,
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            } else {
                items(reminders, key = { it.id }) { reminder ->
                    Column(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                reminder.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = style.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onDelete(reminder) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除提醒", tint = style.danger)
                            }
                        }
                        Text(ReminderTime.display(reminder.remindAt), style = MaterialTheme.typography.labelMedium, color = style.accent)
                        if (reminder.note.isNotBlank()) Text(reminder.note, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                        Text(statusLabel(reminder), style = MaterialTheme.typography.labelSmall, color = statusColor(reminder.status, style.success, style.danger, style.textSecondary))
                        if (reminder.status == ReminderStatus.SCHEDULED) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "已完成",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.accent,
                                    modifier = Modifier.clickable { onDone(reminder) }.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                                Text(
                                    "取消提醒",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.danger,
                                    modifier = Modifier.clickable { onCancel(reminder) }.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun statusLabel(reminder: Reminder): String = when (reminder.status) {
    ReminderStatus.SCHEDULED -> if (reminder.scheduleState == "MISSED") "已错过（未触发）" else "已排程（非精确，系统可能延迟）"
    ReminderStatus.FIRED -> "已到点提醒"
    ReminderStatus.CANCELLED -> "已取消"
    ReminderStatus.DONE -> "已完成"
    else -> reminder.status
}

private fun statusColor(status: String, success: androidx.compose.ui.graphics.Color, danger: androidx.compose.ui.graphics.Color, secondary: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color =
    when (status) {
        ReminderStatus.FIRED, ReminderStatus.DONE -> success
        ReminderStatus.CANCELLED -> danger
        else -> secondary
    }

@Composable
private fun PlanTab(
    state: LifeUiState,
    plans: List<com.aichat.app.domain.model.PlanItem>,
    canUse: Boolean,
    onTitleChange: (String) -> Unit,
    onConstraintsChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onAdd: () -> Unit,
    onConfirm: (com.aichat.app.domain.model.PlanItem) -> Unit,
    onReopen: (com.aichat.app.domain.model.PlanItem) -> Unit,
    onUpdate: (com.aichat.app.domain.model.PlanItem, String, String, String, String) -> Unit,
    onDelete: (com.aichat.app.domain.model.PlanItem) -> Unit,
) {
    val style = LocalGlassStyle.current
    var editingPlan by remember { mutableStateOf<com.aichat.app.domain.model.PlanItem?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editConstraints by remember { mutableStateOf("") }
    var editContent by remember { mutableStateOf("") }
    var editChangeNote by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Text(
            "方案用于旅行、项目等具体事项：区分草稿与已确认版本，修改生成新版本并保留变更记录。聊天时好友会读取当前有效方案；用户确认前旧方案仍然有效。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                .glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
        if (canUse) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = state.planTitle,
                    onValueChange = onTitleChange,
                    placeholder = { Text("方案标题，如：日本七日自由行") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = state.planConstraints,
                    onValueChange = onConstraintsChange,
                    placeholder = { Text("约束：人数、日期、预算、必须保留的安排等") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                    maxLines = 2,
                )
                OutlinedTextField(
                    value = state.planContent,
                    onValueChange = onContentChange,
                    placeholder = { Text("当前方案内容") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                    maxLines = 4,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = onAdd, enabled = state.planTitle.isNotBlank()) { Text("保存为草稿") }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = 6.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (plans.isEmpty()) {
                item {
                    Text(
                        if (canUse) "还没有方案。可以在上方创建，或在聊天中使用「调整方案」；生成建议需要你确认后才会更新。" else "还没有方案。",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.textSecondary,
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            } else {
                items(plans, key = { it.id }) { plan ->
                    Column(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                plan.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = style.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "v${plan.version} · ${com.aichat.app.domain.model.PlanState.label(plan.state)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (plan.isConfirmed) style.success else style.accent,
                            )
                            IconButton(onClick = { onDelete(plan) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除方案", tint = style.danger)
                            }
                        }
                        if (plan.constraints.isNotBlank()) Text("约束：${plan.constraints}", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                        if (plan.content.isNotBlank()) Text(plan.content, style = MaterialTheme.typography.bodySmall, color = style.textPrimary)
                        plan.changeNote?.takeIf { it.isNotBlank() }?.let {
                            Text("最近变更：$it", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!plan.isConfirmed) {
                                Text(
                                    "确认方案",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.accent,
                                    modifier = Modifier.clickable { onConfirm(plan) }.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            } else {
                                Text(
                                    "改为草稿继续修改",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.accent,
                                    modifier = Modifier.clickable { onReopen(plan) }.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                "修改方案",
                                style = MaterialTheme.typography.labelSmall,
                                color = style.accent,
                                modifier = Modifier.clickable {
                                    editingPlan = plan
                                    editTitle = plan.title
                                    editConstraints = plan.constraints
                                    editContent = plan.content
                                    editChangeNote = ""
                                }.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    editingPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { editingPlan = null },
            title = { Text("修改方案（生成新版本）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(editTitle, { editTitle = it.take(80) }, label = { Text("标题") }, singleLine = true, colors = glassTextFieldColors())
                    OutlinedTextField(editConstraints, { editConstraints = it.take(2000) }, label = { Text("约束") }, maxLines = 3, colors = glassTextFieldColors())
                    OutlinedTextField(editContent, { editContent = it.take(8000) }, label = { Text("方案内容") }, maxLines = 6, colors = glassTextFieldColors())
                    OutlinedTextField(editChangeNote, { editChangeNote = it.take(300) }, label = { Text("本次变更说明") }, placeholder = { Text("如：预算从 10000 改为 8000，保留看展日") }, colors = glassTextFieldColors())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdate(plan, editTitle, editConstraints, editContent, editChangeNote.ifBlank { "修改方案" })
                    editingPlan = null
                }, enabled = editTitle.isNotBlank()) { Text("保存新版本") }
            },
            dismissButton = { TextButton(onClick = { editingPlan = null }) { Text("取消") } },
        )
    }
}
