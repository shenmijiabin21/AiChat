package com.aichat.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onBack: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    val messages = state.displayMessages
    var showMembers by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        if (state.isGroup) {
                            Text(state.groupTitle ?: "群聊", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${state.groupMembers.size} 位成员",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(state.friend?.name ?: "聊天", fontWeight = FontWeight.SemiBold)
                            state.friend?.let { friend ->
                                val model = friend.model ?: "跟随渠道默认模型"
                                Text(model, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (state.isGroup) {
                        IconButton(onClick = { showMembers = true }) {
                            Icon(Icons.Filled.Group, contentDescription = "群成员")
                        }
                    }
                },
            )
        },
        bottomBar = {
            ChatInputBar(
                value = state.input,
                editing = state.editingMessageId != null,
                isGroup = state.isGroup,
                members = state.groupMembers,
                onValueChange = viewModel::onInputChange,
                isGenerating = state.isGenerating,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onCancelEdit = viewModel::cancelEdit,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.errorMessage != null) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (!state.isGenerating) {
                            Text(
                                text = "重试",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 12.dp).clickable { viewModel.regenerate() },
                            )
                        }
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    val sender = if (message.senderType == MessageSender.FRIEND) {
                        if (state.isGroup) state.memberById(message.senderFriendId) else state.friend
                    } else null
                    MessageBubble(
                        message = message,
                        friendAvatar = sender?.avatar ?: "🙂",
                        senderName = if (state.isGroup) sender?.name else null,
                        isStreaming = message.id == state.streamingMessageId,
                        onRegenerate = viewModel::regenerate,
                        onEdit = { viewModel.startEdit(message) },
                    )
                }
            }
        }
    }

    if (showMembers) {
        GroupMembersDialog(
            title = state.groupTitle ?: "群成员",
            members = state.groupMembers,
            onDismiss = { showMembers = false },
        )
    }
}

@Composable
private fun GroupMembersDialog(title: String, members: List<com.aichat.app.domain.model.Friend>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                members.forEach { member ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.aichat.app.ui.components.FriendAvatar(avatar = member.avatar, size = 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(member.name, style = MaterialTheme.typography.bodyMedium)
                            if (member.signature.isNotBlank()) {
                                Text(
                                    member.signature,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun MessageBubble(
    message: Message,
    friendAvatar: String,
    senderName: String? = null,
    isStreaming: Boolean,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var menuOpen by remember { mutableStateOf(false) }
    val isUser = message.senderType == MessageSender.USER

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!isUser) {
            Avatar(friendAvatar)
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            if (senderName != null) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(
                    topStart = if (isUser) 16.dp else 4.dp,
                    topEnd = if (isUser) 4.dp else 16.dp,
                    bottomStart = 16.dp,
                    bottomEnd = 16.dp,
                ),
                color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                tonalElevation = if (isUser) 0.dp else 1.dp,
                shadowElevation = if (isUser) 0.dp else 1.dp,
                modifier = Modifier.widthIn(max = 280.dp).clickable { menuOpen = true },
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (!message.reasoningContent.isNullOrBlank()) {
                        Text(
                            text = message.reasoningContent,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    if (message.content.isNotEmpty()) {
                        if (isUser) {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            MarkdownMessage(
                                content = message.content,
                                textColor = MaterialTheme.colorScheme.onSurface,
                                isStreaming = isStreaming,
                            )
                        }
                    }
                    if (isStreaming && message.content.isEmpty()) {
                        Text(
                            text = "正在输入…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (message.status == MessageStatus.ERROR) {
                        Text(
                            text = message.errorMessage ?: "生成失败",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    if (message.status == MessageStatus.STOPPED) {
                        Text(
                            text = "已停止生成",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("复制") },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                    onClick = {
                        clipboard.setText(AnnotatedString(message.content))
                        menuOpen = false
                    },
                )
                if (!isUser && message.status != MessageStatus.STREAMING) {
                    DropdownMenuItem(
                        text = { Text("重新生成") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRegenerate()
                        },
                    )
                }
                if (isUser && message.status != MessageStatus.STREAMING) {
                    DropdownMenuItem(
                        text = { Text("编辑重发") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                }
            }
        }
        if (isUser) {
            Spacer(Modifier.width(8.dp))
            Avatar("我")
        }
    }
}

@Composable
private fun Avatar(text: String) {
    com.aichat.app.ui.components.FriendAvatar(avatar = text, size = 36.dp)
}

@Composable
private fun ChatInputBar(
    value: String,
    editing: Boolean,
    isGroup: Boolean,
    members: List<com.aichat.app.domain.model.Friend>,
    onValueChange: (String) -> Unit,
    isGenerating: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onCancelEdit: () -> Unit,
) {
    var mentionMenu by remember { mutableStateOf(false) }
    Surface(tonalElevation = 2.dp, shadowElevation = 4.dp) {
        Column(Modifier.fillMaxWidth()) {
            if (editing) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "正在编辑消息",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancelEdit) { Text("取消") }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (isGroup && !isGenerating) {
                    Box {
                        IconButton(onClick = { mentionMenu = true }, enabled = members.isNotEmpty()) {
                            Text("@", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        DropdownMenu(expanded = mentionMenu, onDismissRequest = { mentionMenu = false }) {
                            members.forEach { member ->
                                DropdownMenuItem(
                                    text = { Text("@${member.name}") },
                                    leadingIcon = { com.aichat.app.ui.components.FriendAvatar(avatar = member.avatar, size = 24.dp) },
                                    onClick = {
                                        val prefix = if (value.isBlank() || value.endsWith(" ")) "" else " "
                                        onValueChange("$value$prefix@${member.name} ")
                                        mentionMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = {
                        Text(
                            when {
                                editing -> "修改后重新发送…"
                                isGroup -> "发消息…（@成员 可指定谁回复）"
                                else -> "发消息…"
                            }
                        )
                    },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    enabled = !isGenerating,
                    shape = RoundedCornerShape(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                if (isGenerating) {
                    IconButton(onClick = onStop) {
                        Icon(Icons.Filled.Stop, contentDescription = "停止生成", tint = MaterialTheme.colorScheme.error)
                    }
                } else {
                    IconButton(onClick = onSend, enabled = value.isNotBlank()) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (editing) "重新发送" else "发送",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
