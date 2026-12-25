package com.aichat.app.ui.memories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.domain.model.Memory
import com.aichat.app.domain.model.MemoryScope
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors

@Composable
fun MemoriesScreen(
    onBack: () -> Unit,
    viewModel: MemoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val friendMemories by viewModel.memories.collectAsState()
    val globalMemories by viewModel.globalMemories.collectAsState()
    val globalOnly = state.friendId == MemoriesViewModel.GLOBAL_ROUTE
    val listing = if (state.showGlobal) globalMemories else friendMemories
    var pendingClearAll by remember { mutableStateOf(false) }
    val style = LocalGlassStyle.current

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        com.aichat.app.ui.components.GlassNavBar(
            title = if (globalOnly || state.showGlobal) "全局记忆" else "${state.friendName.ifBlank { "好友" }} 的记忆",
            onBack = onBack,
            actions = {
                if (listing.isNotEmpty()) {
                    TextButton(onClick = { pendingClearAll = true }) { Text("清空") }
                }
            },
        )
        Column(Modifier.fillMaxSize()) {
            if (!globalOnly) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !state.showGlobal,
                        onClick = { viewModel.setShowGlobal(false) },
                        label = { Text("好友独立（${friendMemories.size}）") },
                    )
                    FilterChip(
                        selected = state.showGlobal,
                        onClick = { viewModel.setShowGlobal(true) },
                        label = { Text("全局（${globalMemories.size}）") },
                    )
                }
            }
            state.message?.let { text ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text, style = MaterialTheme.typography.bodySmall, color = style.textPrimary, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::consumeMessage) { Text("知道了") }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = viewModel::onInputChange,
                    placeholder = { Text(if (state.showGlobal) "添加全局记忆，所有好友共享" else "添加一条记忆，例如：用户喜欢 Python") },
                    modifier = Modifier.weight(1f),
                    colors = glassTextFieldColors(),
                    maxLines = 3,
                )
                Button(onClick = viewModel::add, enabled = state.input.isNotBlank()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("添加")
                }
            }
            // 添加时重要度选择
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("重要度", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                (1..5).forEach { level ->
                    Text(
                        text = if (level <= state.editingImportance) "★" else "☆",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (level <= state.editingImportance) style.accent else style.textSecondary.copy(alpha = 0.5f),
                        modifier = Modifier
                            .androidxClickable { viewModel.onImportanceChange(level) }
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
                Text("${state.editingImportance}/5", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
            }
            Text(
                text = if (state.showGlobal) {
                    "全局记忆会被所有好友在聊天时按需召回（关键词 + 重要度 + 最近使用）。"
                } else {
                    "启用的记忆会在聊天时按需召回注入；全局记忆也会被当前好友共享。"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            if (listing.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (state.showGlobal) "还没有全局记忆"
                        else "还没有记忆。可以手动添加，或在消息列表对会话「压缩上下文」/「删除聊天记录」时自动提炼。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(listing, key = { it.id }) { memory ->
                        MemoryCard(
                            memory = memory,
                            onToggle = { enabled -> viewModel.setEnabled(memory, enabled) },
                            onEdit = { viewModel.startEdit(memory) },
                            onDelete = { viewModel.delete(memory) },
                        )
                    }
                }
            }
        }
    }

    state.editingId?.let {
        AlertDialog(
            onDismissRequest = viewModel::cancelEdit,
            title = { Text("编辑记忆") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.editingText,
                        onValueChange = viewModel::onEditTextChange,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                        maxLines = 5,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("重要度", style = MaterialTheme.typography.labelMedium)
                        (1..5).forEach { level ->
                            Text(
                                text = if (level <= state.editingImportance) "★" else "☆",
                                color = if (level <= state.editingImportance) style.accent else style.textSecondary,
                                modifier = Modifier
                                    .androidxClickable { viewModel.onImportanceChange(level) }
                                    .padding(horizontal = 2.dp),
                            )
                        }
                        Text("${state.editingImportance}/5", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::confirmEdit) { Text("保存") } },
            dismissButton = { TextButton(onClick = viewModel::cancelEdit) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (pendingClearAll) {
        AlertDialog(
            onDismissRequest = { pendingClearAll = false },
            title = { Text(if (state.showGlobal) "清空全局记忆" else "清空所有记忆") },
            text = { Text("将删除 ${listing.size} 条记忆，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAll(listing)
                    pendingClearAll = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingClearAll = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun Modifier.androidxClickable(onClick: () -> Unit): Modifier =
    this.then(Modifier.clickable(onClick = onClick))

@Composable
private fun MemoryCard(
    memory: Memory,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val style = LocalGlassStyle.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), elevation = 6.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = memory.content,
            style = MaterialTheme.typography.bodyMedium,
            color = if (memory.enabled) style.textPrimary else style.textSecondary,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = buildString {
                    append(memory.source.label)
                    append(" · ")
                    append(if (memory.scope == MemoryScope.GLOBAL) "全局" else "好友独立")
                    append(" · 重要度 ${memory.importance}/5")
                },
                style = MaterialTheme.typography.labelSmall,
                color = style.accent,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.width(18.dp), tint = style.textSecondary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.width(18.dp), tint = style.textSecondary)
            }
            Switch(checked = memory.enabled, onCheckedChange = onToggle)
        }
    }
}
