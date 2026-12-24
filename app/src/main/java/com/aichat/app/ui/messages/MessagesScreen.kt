package com.aichat.app.ui.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.ui.components.EmptyPlaceholder
import com.aichat.app.ui.components.FriendAvatar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagesScreen(
    onThreadClick: (String) -> Unit = {},
    onOpenGroupEdit: (String) -> Unit = {},
    viewModel: MessagesViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    var pendingClear by remember { mutableStateOf<ThreadItem?>(null) }
    var pendingDeleteGroup by remember { mutableStateOf<ThreadItem?>(null) }

    if (items.isEmpty()) {
        EmptyPlaceholder(
            title = stringResource(R.string.messages_placeholder_title),
            body = stringResource(R.string.messages_placeholder_body),
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            message?.let { text ->
                item(key = "banner") {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::consumeMessage) { Text("知道了") }
                        }
                    }
                }
            }
            items(items, key = { it.thread.id }) { item ->
                ThreadRow(
                    item = item,
                    onClick = { onThreadClick(item.thread.id) },
                    onTogglePinned = { viewModel.setPinned(item.thread.id, !item.thread.pinned) },
                    onToggleMuted = { viewModel.setMuted(item.thread.id, !item.thread.muted) },
                    onCompress = { viewModel.compressThread(item.thread.id) },
                    onClear = { pendingClear = item },
                    onGroupSettings = { onOpenGroupEdit(item.thread.id) },
                    onDeleteGroup = { pendingDeleteGroup = item },
                )
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
        }
        if (busy) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("正在处理…", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    pendingClear?.let { item ->
        val isGroup = item.isGroup
        AlertDialog(
            onDismissRequest = { pendingClear = null },
            title = { Text(if (isGroup) "清空群聊记录" else "删除聊天记录") },
            text = {
                Text(
                    if (isGroup) "清空群聊的所有消息，无法恢复（群成员保持不变）。"
                    else "删除前会先用模型把这段对话提炼为好友的长期记忆，然后清空消息。消息删除后无法恢复。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearThreadWithMemory(item.thread.id)
                    pendingClear = null
                }) { Text(if (isGroup) "清空" else "删除并生成记忆") }
            },
            dismissButton = {
                TextButton(onClick = { pendingClear = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    pendingDeleteGroup?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDeleteGroup = null },
            title = { Text("删除群聊") },
            text = { Text("将删除「${item.title}」的群聊、全部消息和成员关系，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteGroup(item.thread.id)
                    pendingDeleteGroup = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteGroup = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun ThreadRow(
    item: ThreadItem,
    onClick: () -> Unit,
    onTogglePinned: () -> Unit,
    onToggleMuted: () -> Unit,
    onCompress: () -> Unit,
    onClear: () -> Unit,
    onGroupSettings: () -> Unit,
    onDeleteGroup: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thread = item.thread
    val title = item.title
    val avatar = item.avatar
    val preview = thread.lastMessagePreview?.takeIf { it.isNotBlank() } ?: "还没有消息"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            BadgedBox(
                badge = {
                    if (thread.unreadCount > 0 && !thread.muted) {
                        Badge { Text(if (thread.unreadCount > 99) "99+" else thread.unreadCount.toString()) }
                    }
                }
            ) {
                FriendAvatar(avatar = avatar, size = 44.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (thread.pinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "已置顶",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp).padding(end = 2.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (thread.unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatTime(thread.lastMessageAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (thread.muted) {
                    Icon(
                        Icons.Filled.NotificationsOff,
                        contentDescription = "免打扰",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Text("⋯", style = MaterialTheme.typography.titleLarge)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (thread.pinned) "取消置顶" else "置顶") },
                    leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                    onClick = { menuOpen = false; onTogglePinned() },
                )
                DropdownMenuItem(
                    text = { Text(if (thread.muted) "取消免打扰" else "免打扰") },
                    leadingIcon = { Icon(Icons.Filled.NotificationsOff, contentDescription = null) },
                    onClick = { menuOpen = false; onToggleMuted() },
                )
                DropdownMenuItem(
                    text = { Text("压缩上下文") },
                    leadingIcon = { Icon(Icons.Filled.Compress, contentDescription = null) },
                    onClick = { menuOpen = false; onCompress() },
                )
                if (item.isGroup) {
                    DropdownMenuItem(
                        text = { Text("群设置") },
                        leadingIcon = { Icon(Icons.Filled.Group, contentDescription = null) },
                        onClick = { menuOpen = false; onGroupSettings() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (item.isGroup) "清空群聊记录" else "删除聊天记录") },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = { menuOpen = false; onClear() },
                )
                if (item.isGroup) {
                    DropdownMenuItem(
                        text = { Text("删除群聊") },
                        leadingIcon = { Icon(Icons.Filled.DeleteForever, contentDescription = null) },
                        onClick = { menuOpen = false; onDeleteGroup() },
                    )
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val now = System.currentTimeMillis()
    val sameDay = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(now)) ==
        SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(timestamp))
    return if (sameDay) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
    } else {
        SimpleDateFormat("MM/dd", Locale.getDefault()).format(Date(timestamp))
    }
}
