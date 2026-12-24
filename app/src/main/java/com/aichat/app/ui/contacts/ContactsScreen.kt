package com.aichat.app.ui.contacts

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.domain.model.Friend
import com.aichat.app.ui.components.EmptyPlaceholder
import com.aichat.app.ui.components.FriendAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    onFriendClick: (String) -> Unit = {},
    onAddFriend: () -> Unit = {},
    onOpenMemories: (String) -> Unit = {},
    onCreateGroup: () -> Unit = {},
    viewModel: ContactsViewModel = hiltViewModel(),
) {
    val friends by viewModel.friends.collectAsState()
    var pendingDelete by remember { mutableStateOf<Friend?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAddFriend) {
                Icon(Icons.Filled.PersonAdd, contentDescription = stringResource(R.string.friend_add))
            }
        },
    ) { padding ->
        if (friends.isEmpty()) {
            EmptyPlaceholder(
                title = stringResource(R.string.contacts_placeholder_title),
                body = stringResource(R.string.contacts_placeholder_body),
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                item(key = "create_group") {
                    ListItem(
                        leadingContent = {
                            Box(
                                modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        },
                        headlineContent = { Text("发起群聊", fontWeight = FontWeight.Medium) },
                        supportingContent = { Text("选择多位 AI 好友，一起在群里聊天") },
                        modifier = Modifier.clickable(onClick = onCreateGroup),
                    )
                    HorizontalDivider()
                }
                items(friends, key = { it.id }) { friend ->
                    FriendRow(
                        friend = friend,
                        onClick = { onFriendClick(friend.id) },
                        onOpenMemories = { onOpenMemories(friend.id) },
                        onDelete = { pendingDelete = friend },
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
private fun FriendRow(friend: Friend, onClick: () -> Unit, onOpenMemories: () -> Unit, onDelete: () -> Unit) {
    ListItem(
        leadingContent = {
            FriendAvatar(avatar = friend.avatar, size = 44.dp)
        },
        headlineContent = { Text(friend.name, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(friend.signature.ifBlank { "暂无个性签名" }, maxLines = 1) },
        trailingContent = {
            Row {
                IconButton(onClick = onOpenMemories) {
                    Icon(Icons.Filled.Psychology, contentDescription = "记忆", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "删除好友", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
