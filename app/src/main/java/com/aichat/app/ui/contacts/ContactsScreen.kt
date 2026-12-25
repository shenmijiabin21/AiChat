package com.aichat.app.ui.contacts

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.domain.model.Friend
import com.aichat.app.ui.GlassTabBarSpace
import com.aichat.app.ui.components.EmptyPlaceholder
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.blueGlass
import com.aichat.app.ui.theme.touchGlint
import com.aichat.app.domain.role.RoleTemplateRegistry

@Composable
fun ContactsScreen(
    onFriendClick: (String) -> Unit = {},
    onAddFriend: () -> Unit = {},
    onOpenMemories: (String) -> Unit = {},
    onCreateGroup: () -> Unit = {},
    onOpenFriendEdit: (String) -> Unit = {},
    viewModel: ContactsViewModel = hiltViewModel(),
) {
    val friends by viewModel.friends.collectAsState()
    val message by viewModel.message.collectAsState()
    var pendingDelete by remember { mutableStateOf<Friend?>(null) }
    val style = LocalGlassStyle.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) viewModel.importConfig(raw)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // 页头：标题 + 好友数 + 右侧两个玻璃按钮（发起群聊 / 添加好友）
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 22.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("AI 伙伴", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = style.textPrimary, letterSpacing = 1.sp)
                Text(
                    "${friends.size} 位好友",
                    style = MaterialTheme.typography.labelMedium,
                    color = style.textSecondary,
                )
            }
            com.aichat.app.ui.GlassIconButton(
                onClick = onCreateGroup,
                icon = Icons.Filled.GroupAdd,
                contentDescription = "发起群聊",
                tint = style.accent,
            )
            Spacer(Modifier.width(8.dp))
            com.aichat.app.ui.GlassIconButton(
                onClick = onAddFriend,
                icon = Icons.Filled.PersonAdd,
                contentDescription = stringResource(R.string.friend_add),
                tint = style.accent,
            )
        }
        message?.let { text ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.bodySmall, color = style.textPrimary, modifier = Modifier.weight(1f))
                Text(
                    "知道了",
                    style = MaterialTheme.typography.labelMedium,
                    color = style.accent,
                    modifier = Modifier.clickable { viewModel.consumeMessage() }.padding(8.dp),
                )
            }
        }

        if (friends.isEmpty()) {
            EmptyPlaceholder(
                title = stringResource(R.string.contacts_placeholder_title),
                body = stringResource(R.string.contacts_placeholder_body),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = GlassTabBarSpace + 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "create_group") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(20.dp), strong = true, elevation = 5.dp)
                            .touchGlint()
                            .clickable(onClick = onCreateGroup)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(42.dp).blueGlass(CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("发起群聊", style = MaterialTheme.typography.titleMedium, color = style.textPrimary, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = style.textSecondary)
                    }
                }
                items(friends, key = { it.id }) { friend ->
                    FriendCard(
                        friend = friend,
                        onClick = { onFriendClick(friend.id) },
                        onOpenMemories = { onOpenMemories(friend.id) },
                        onDelete = { pendingDelete = friend },
                        onEdit = { onOpenFriendEdit(friend.id) },
                        onClone = { viewModel.clone(friend.id) },
                    )
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除好友") },
            text = { Text("删除「${target.name}」及其聊天记录？") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun FriendCard(
    friend: Friend,
    onClick: () -> Unit,
    onOpenMemories: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onClone: () -> Unit,
) {
    val style = LocalGlassStyle.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), elevation = 5.dp)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.glass(CircleShape, strong = true, elevation = 2.dp).padding(2.dp)) {
            FriendAvatar(avatar = friend.avatar, size = 54.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = friend.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = style.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = friend.signature.ifBlank { RoleTemplateRegistry.titleOf(friend.templateId) ?: "AI 伙伴" },
                style = MaterialTheme.typography.labelMedium,
                color = style.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOpenMemories) {
            Icon(Icons.Filled.Psychology, contentDescription = "记忆", tint = style.accent)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "更多", tint = style.textSecondary)
            }
            androidx.compose.material3.DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = style.surfaceBottom,
            ) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("编辑资料") },
                    onClick = { menuOpen = false; onEdit() },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("克隆好友") },
                    onClick = { menuOpen = false; onClone() },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("删除好友") },
                    onClick = { menuOpen = false; onDelete() },
                )
            }
        }
    }
}
