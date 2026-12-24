package com.aichat.app.ui.memories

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.shape.RoundedCornerShape
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors
import com.aichat.app.ui.theme.LocalGlassStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesScreen(
    onBack: () -> Unit,
    viewModel: MemoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val memories by viewModel.memories.collectAsState()
    var pendingClearAll by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        com.aichat.app.ui.components.GlassNavBar(
            title = "${state.friendName.ifBlank { "好友" }} 的记忆",
            onBack = onBack,
            actions = {
                if (memories.isNotEmpty()) {
                    TextButton(onClick = { pendingClearAll = true }) { Text("清空") }
                }
            },
        )
        Column(Modifier.fillMaxSize()) {
            state.message?.let { text ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text, style = MaterialTheme.typography.bodySmall, color = LocalGlassStyle.current.textPrimary, modifier = Modifier.weight(1f))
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
                    placeholder = { Text("添加一条记忆，例如：用户喜欢 Python") },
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
            Text(
                text = "启用的记忆会在每次聊天时附带给模型；来自「上下文压缩」或「删除聊天记录」的记忆可在此编辑或停用。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            if (memories.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "还没有记忆。可以手动添加，或在消息列表对会话「压缩上下文」/「删除聊天记录」时自动提炼。",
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
                    items(memories, key = { it.id }) { memory ->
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
                OutlinedTextField(
                    value = state.editingText,
                    onValueChange = viewModel::onEditTextChange,
                    modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    maxLines = 5,
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmEdit) { Text("保存") } },
            dismissButton = { TextButton(onClick = viewModel::cancelEdit) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (pendingClearAll) {
        AlertDialog(
            onDismissRequest = { pendingClearAll = false },
            title = { Text("清空所有记忆") },
            text = { Text("将删除这位好友的全部 ${memories.size} 条记忆，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAll(memories)
                    pendingClearAll = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingClearAll = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun MemoryCard(
    memory: Memory,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = memory.content,
                style = MaterialTheme.typography.bodyMedium,
                color = if (memory.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = memory.source.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.width(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.width(18.dp))
                }
                Switch(checked = memory.enabled, onCheckedChange = onToggle)
            }
        }
    }
}
