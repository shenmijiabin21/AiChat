package com.aichat.app.ui.group

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.ui.theme.glassTextFieldColors
import com.aichat.app.ui.components.FriendAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupEditScreen(
    onBack: () -> Unit,
    onCreated: (String) -> Unit,
    viewModel: GroupEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.finished) {
        if (state.finished) {
            state.resultThreadId?.let(onCreated) ?: onBack()
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        com.aichat.app.ui.components.GlassNavBar(
            title = if (state.isNew) "发起群聊" else "群设置",
            onBack = onBack,
        )
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                label = { Text(if (state.isNew) "群名称（可选，留空自动生成）" else "群名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        colors = glassTextFieldColors(),
            )
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("每轮最多回复人数（模型调用预算）", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val options = listOf(1, 2, 3, 4, 6, 8)
                    options.forEach { option ->
                        val selected = (state.maxReplyPerRound ?: com.aichat.app.domain.group.GroupReplyOrchestrator.DEFAULT_MAX_REPLY_PER_ROUND) == option
                        androidx.compose.material3.FilterChip(
                            selected = selected,
                            onClick = { viewModel.setMaxReplyPerRound(option) },
                            label = { Text(option.toString()) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("选择群成员（${state.selectedIds.size}）", style = MaterialTheme.typography.labelLarge)
                if (state.isNew && state.allFriends.isNotEmpty()) {
                    Text(
                        text = "全选",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            state.allFriends.forEach { if (it.id !in state.selectedIds) viewModel.toggleMember(it.id) }
                        },
                    )
                }
            }
            if (state.errorMessage != null) {
                Text(
                    state.errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            if (state.allFriends.isEmpty()) {
                Text(
                    "还没有 AI 好友，先去「通讯录」添加一位吧。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(state.allFriends, key = { it.id }) { friend ->
                        val selected = friend.id in state.selectedIds
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.toggleMember(friend.id) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = selected, onCheckedChange = { viewModel.toggleMember(friend.id) })
                            FriendAvatar(avatar = friend.avatar, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(friend.name, fontWeight = FontWeight.Medium)
                                Text(
                                    friend.signature.ifBlank { "暂无个性签名" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            Button(
                onClick = viewModel::save,
                enabled = state.selectedIds.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) { Text(if (state.isNew) "创建群聊" else "保存") }
        }
    }
}
