package com.aichat.app.ui.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.MoodEntry
import com.aichat.app.domain.role.ReminderTime
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.components.RoleTabs
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 陪伴记录面板（贴心朋友）：心情日记按日期查看/删除，重要事件逐条控制是否进入上下文，本地问候提示。 */
@Composable
fun CompanionPanelScreen(
    onBack: () -> Unit,
    viewModel: CompanionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val moods by viewModel.moods.collectAsState()
    val events by viewModel.events.collectAsState()
    val style = LocalGlassStyle.current
    var tab by remember { mutableStateOf(0) }
    var pendingClearMoods by remember { mutableStateOf(false) }
    var pendingClearEvents by remember { mutableStateOf(false) }
    var editingMood by remember { mutableStateOf<MoodEntry?>(null) }
    var editMoodText by remember { mutableStateOf("") }
    var editNoteText by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        GlassNavBar(title = "${state.friendName.ifBlank { "好友" }} · 陪伴记录", onBack = onBack)
        RoleTabs(
            sections = listOf("心情日记" to moods.size, "重要回忆" to events.size, "问候提示" to state.greetingPrompts.size),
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
        when (tab) {
            0 -> MoodTab(
                moods = moods,
                canUse = viewModel.canUseMood,
                onDelete = viewModel::deleteMood,
                onEdit = { entry ->
                    editingMood = entry
                    editMoodText = entry.mood
                    editNoteText = entry.note.orEmpty()
                },
                onClear = { pendingClearMoods = true },
            )
            1 -> EventTab(
                events = events,
                canUse = viewModel.canUseEvents,
                onToggleShareable = viewModel::setEventShareable,
                onUpdateOutcome = viewModel::updateEventOutcome,
                onDelete = viewModel::deleteEvent,
                onClear = { pendingClearEvents = true },
            )
            else -> GreetingTab(
                state = state,
                canUse = viewModel.canUseGreeting,
                onInputChange = viewModel::onGreetingInputChange,
                onAdd = viewModel::addGreetingPrompt,
                onRemove = viewModel::removeGreetingPrompt,
            )
        }
    }

    if (pendingClearMoods) {
        AlertDialog(
            onDismissRequest = { pendingClearMoods = false },
            title = { Text("清空心情记录") },
            text = { Text("删除该好友的全部心情日记，无法恢复。") },
            confirmButton = { TextButton(onClick = { pendingClearMoods = false; viewModel.clearMoods() }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { pendingClearMoods = false }) { Text("取消") } },
        )
    }
    if (pendingClearEvents) {
        AlertDialog(
            onDismissRequest = { pendingClearEvents = false },
            title = { Text("清空重要回忆") },
            text = { Text("删除该好友的全部重要事件，无法恢复。") },
            confirmButton = { TextButton(onClick = { pendingClearEvents = false; viewModel.clearEvents() }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { pendingClearEvents = false }) { Text("取消") } },
        )
    }
    editingMood?.let { entry ->
        AlertDialog(
            onDismissRequest = { editingMood = null },
            title = { Text("修改心情记录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editMoodText,
                        onValueChange = { editMoodText = it.take(40) },
                        label = { Text("心情") },
                        singleLine = true,
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = editNoteText,
                        onValueChange = { editNoteText = it.take(500) },
                        label = { Text("备注（可选）") },
                        colors = glassTextFieldColors(),
                        maxLines = 3,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateMood(entry.id, editMoodText, editNoteText.trim().ifEmpty { null })
                    editingMood = null
                }, enabled = editMoodText.isNotBlank()) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingMood = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun MoodTab(
    moods: List<MoodEntry>,
    canUse: Boolean,
    onDelete: (String) -> Unit,
    onEdit: (MoodEntry) -> Unit,
    onClear: () -> Unit,
) {
    val style = LocalGlassStyle.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = 6.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!canUse) {
            item { HintCard("当前好友未启用「心情记录」能力。已保存的记录仍可查看和删除；在好友编辑页开启后可在聊天中记录新心情。") }
        }
        if (moods.isEmpty()) {
            item { HintCard(if (canUse) "还没有心情记录。在聊天中让好友发心情卡片，由你选择并确认后才会保存。" else "还没有心情记录。") }
        } else {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text("清空全部", color = style.danger, fontWeight = FontWeight.Medium,
                        modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                            .androidxClickable(onClear).padding(horizontal = 10.dp, vertical = 5.dp))
                }
            }
            items(moods, key = { it.id }) { entry ->
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.mood, style = MaterialTheme.typography.titleMedium, color = style.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(formatDay(entry.entryDate), style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                        IconButton(onClick = { onEdit(entry) }) {
                            Icon(Icons.Filled.Edit, contentDescription = "修改心情", tint = style.accent)
                        }
                        IconButton(onClick = { onDelete(entry.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除心情", tint = style.danger)
                        }
                    }
                    entry.note?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = style.textPrimary)
                    }
                    Text("仅记录你自己选择的内容，私密保存在本机", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun EventTab(
    events: List<ImportantEvent>,
    canUse: Boolean,
    onToggleShareable: (ImportantEvent, Boolean) -> Unit,
    onUpdateOutcome: (ImportantEvent, String?, String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
) {
    val style = LocalGlassStyle.current
    var editingOutcome by remember { mutableStateOf<ImportantEvent?>(null) }
    var outcomeText by remember { mutableStateOf("") }
    var outcomeFollowUp by remember { mutableStateOf(com.aichat.app.domain.model.EventFollowUp.PENDING) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = 6.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!canUse) item { HintCard("当前好友未启用「重要回忆」能力；已保存的事件仍可查看和删除，不会进入上下文。") }
        if (events.isEmpty()) {
            item { HintCard(if (canUse) "还没有重要事件。在聊天中由你确认后保存，默认不会进入上下文，需要你逐条允许。" else "还没有重要事件。") }
        } else {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text("清空全部", color = style.danger, fontWeight = FontWeight.Medium,
                        modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                            .androidxClickable(onClear).padding(horizontal = 10.dp, vertical = 5.dp))
                }
            }
            items(events, key = { it.id }) { event ->
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(event.title, style = MaterialTheme.typography.titleMedium, color = style.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            com.aichat.app.domain.model.EventFollowUp.label(event.followUp),
                            style = MaterialTheme.typography.labelSmall,
                            color = when (event.followUp) {
                                com.aichat.app.domain.model.EventFollowUp.DONE -> style.success
                                com.aichat.app.domain.model.EventFollowUp.DROPPED -> style.textSecondary
                                else -> style.accent
                            },
                        )
                        IconButton(onClick = { onDelete(event.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除事件", tint = style.danger)
                        }
                    }
                    if (event.detail.isNotBlank()) Text(event.detail, style = MaterialTheme.typography.bodyMedium, color = style.textPrimary)
                    if (!event.outcome.isNullOrBlank()) {
                        Text("结果/进展：${event.outcome}", style = MaterialTheme.typography.bodySmall, color = style.success)
                    }
                    Text(
                        "发生于 ${formatDay(event.effectiveTime)} · 记录于 ${formatDay(event.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                    Text(
                        "更新结果与跟进",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.accent,
                        modifier = Modifier.androidxClickable {
                            editingOutcome = event
                            outcomeText = event.outcome.orEmpty()
                            outcomeFollowUp = event.followUp
                        }.padding(vertical = 4.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (event.shareable) "已允许进入上下文" else "不进入上下文（仅本地保存）",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (event.shareable) style.accent else style.textSecondary,
                        )
                        Switch(checked = event.shareable, onCheckedChange = { onToggleShareable(event, it) }, enabled = canUse)
                    }
                }
            }
        }
    }

    editingOutcome?.let { target ->
        AlertDialog(
            onDismissRequest = { editingOutcome = null },
            title = { Text("更新「${target.title}」的结果") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = outcomeText,
                        onValueChange = { outcomeText = it.take(500) },
                        label = { Text("后续进展 / 结果（可选）") },
                        placeholder = { Text("如：面试通过了 / 已经改到下周三") },
                        maxLines = 4,
                        colors = glassTextFieldColors(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        com.aichat.app.domain.model.EventFollowUp.options.forEach { (value, label) ->
                            val selected = outcomeFollowUp == value
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) style.onAccent else style.textPrimary,
                                modifier = Modifier
                                    .glass(RoundedCornerShape(12.dp), strong = true, elevation = 0.dp)
                                    .then(if (selected) Modifier.background(style.accent, RoundedCornerShape(12.dp)) else Modifier)
                                    .androidxClickable { outcomeFollowUp = value }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateOutcome(target, outcomeText.trim().ifEmpty { null }, outcomeFollowUp)
                    editingOutcome = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingOutcome = null }) { Text("取消") } },
        )
    }
}

private fun androidx.compose.ui.Modifier.androidxBackground(
    color: androidx.compose.ui.graphics.Color,
    shape: androidx.compose.foundation.shape.RoundedCornerShape,
): androidx.compose.ui.Modifier = this.background(color, shape)

@Composable
private fun GreetingTab(
    state: CompanionUiState,
    canUse: Boolean,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    val style = LocalGlassStyle.current
    Column(Modifier.fillMaxSize().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HintCard(
            if (canUse) "本地问候提示：只填入聊天输入框供你修改后发送，不会自动发消息，也不会调用模型。"
            else "当前好友未启用「主动问候」能力；已保存的提示仍保留，开启后可一键使用。"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.greetingInput,
                onValueChange = onInputChange,
                placeholder = { Text("如：今天过得怎么样？") },
                modifier = Modifier.weight(1f),
                colors = glassTextFieldColors(),
                maxLines = 2,
            )
            Button(onClick = onAdd, enabled = canUse && state.greetingInput.isNotBlank()) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("添加")
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.greetingPrompts, key = { it }) { prompt ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(prompt, color = style.textPrimary, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onRemove(prompt) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "移除问候提示", tint = style.danger)
                    }
                }
            }
        }
    }
}

@Composable
private fun HintCard(text: String) {
    val style = LocalGlassStyle.current
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = style.textSecondary,
        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

private fun androidx.compose.ui.Modifier.androidxClickable(onClick: () -> Unit): androidx.compose.ui.Modifier =
    this.clickable(onClick = onClick)

private fun formatDay(epochMs: Long): String =
    try {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(ReminderTime.startOfDay(epochMs)))
    } catch (e: Exception) {
        ""
    }
