package com.aichat.app.ui.messages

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun MessagesScreen(
    onThreadClick: (String) -> Unit = {},
    onOpenGroupEdit: (String) -> Unit = {},
    onFriendClick: (String) -> Unit = {},
    onSeeAllPartners: () -> Unit = {},
    onAddFriend: () -> Unit = {},
    viewModel: MessagesViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    val partners by viewModel.partners.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()
    var pendingClear by remember { mutableStateOf<ThreadItem?>(null) }
    var pendingDeleteGroup by remember { mutableStateOf<ThreadItem?>(null) }
    var query by remember { mutableStateOf("") }
    val style = LocalGlassStyle.current

    val filteredItems = remember(items, query) {
        val q = query.trim()
        if (q.isEmpty()) items
        else items.filter { item ->
            item.title.contains(q, ignoreCase = true) ||
                (item.thread.lastMessagePreview ?: "").contains(q, ignoreCase = true)
        }
    }
    val filteredPartners = remember(partners, query) {
        val q = query.trim()
        if (q.isEmpty()) partners
        else partners.filter { it.name.contains(q, ignoreCase = true) || it.signature.contains(q, ignoreCase = true) }
    }

    Column(Modifier.fillMaxSize()) {
        // 顶部栏：头像 + 标题 + 加号
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val meName = userSettings.userName.ifBlank { "我" }
            com.aichat.app.ui.components.UserAvatar(
                name = meName,
                avatar = userSettings.userAvatar,
                size = 42.dp,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "消息",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = style.textPrimary,
                letterSpacing = 1.sp,
                modifier = Modifier.weight(1f),
            )
            com.aichat.app.ui.GlassIconButton(
                onClick = onAddFriend,
                icon = Icons.Filled.Add,
                contentDescription = stringResource(R.string.friend_add),
                tint = style.textPrimary,
            )
        }

        // 搜索框
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "搜索聊天、AI 伙伴或内容",
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
        )

        if (items.isEmpty() && partners.isEmpty()) {
            EmptyPlaceholder(
                title = stringResource(R.string.messages_placeholder_title),
                body = stringResource(R.string.messages_placeholder_body),
            )
        } else {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = GlassTabBarSpace + 16.dp),
                ) {
                    message?.let { text ->
                        item(key = "banner") {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .fillMaxWidth()
                                    .glass(RoundedCornerShape(20.dp), elevation = 0.dp)
                                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text, style = MaterialTheme.typography.bodySmall, color = style.textPrimary, modifier = Modifier.weight(1f))
                                TextButton(onClick = viewModel::consumeMessage) { Text("知道了") }
                            }
                        }
                    }

                    // 推荐 AI 伙伴
                    if (filteredPartners.isNotEmpty()) {
                        item(key = "partners_header") {
                            SectionHeader(
                                title = "推荐 AI 伙伴",
                                action = "查看全部",
                                onAction = onSeeAllPartners,
                                modifier = Modifier.padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
                            )
                        }
                        item(key = "partners_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(filteredPartners, key = { "partner-${it.id}" }) { friend ->
                                    PartnerCard(friend = friend, onClick = { onFriendClick(friend.id) })
                                }
                            }
                        }
                    }

                    // 最近聊天
                    if (filteredItems.isNotEmpty()) {
                        item(key = "recent_header") {
                            SectionHeader(
                                title = "最近聊天",
                                modifier = Modifier.padding(start = 18.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
                            )
                        }
                        items(filteredItems, key = { it.thread.id }) { item ->
                            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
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
                            }
                        }
                    } else if (query.isNotBlank()) {
                        item(key = "empty_search") {
                            Text(
                                "没有找到匹配的聊天",
                                style = MaterialTheme.typography.bodyMedium,
                                color = style.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                if (busy) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .glass(RoundedCornerShape(50), strong = true, elevation = 8.dp)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = style.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("正在处理…", style = MaterialTheme.typography.bodySmall, color = style.textPrimary)
                    }
                }
            }
        }
    }

    pendingClear?.let { item ->
        val isGroup = item.isGroup
        AlertDialog(
            onDismissRequest = { pendingClear = null },
            containerColor = style.surfaceBottom,
            title = { Text(if (isGroup) "清空群聊记录" else "删除聊天记录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isGroup) "清空群聊的所有消息，无法恢复（群成员保持不变）。"
                        else "聊天记录删除后无法恢复。可选择是否先调用模型把这段对话提炼为好友的长期记忆（会产生一次模型请求）："
                    )
                    if (!isGroup) {
                        Text(
                            "仅删除：不发模型请求，直接清空消息。\n" +
                                "先提炼再删除：调用模型提炼长期记忆，成功后再清空；提炼失败则保留记录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.textSecondary,
                        )
                    }
                }
            },
            confirmButton = {
                if (isGroup) {
                    TextButton(onClick = {
                        viewModel.clearThreadOnly(item.thread.id)
                        pendingClear = null
                    }) { Text("清空") }
                } else {
                    Text(
                        text = "先提炼再删除",
                        color = style.accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable {
                                viewModel.clearThreadWithMemory(item.thread.id)
                                pendingClear = null
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            },
            dismissButton = {
                if (isGroup) {
                    TextButton(onClick = { pendingClear = null }) { Text(stringResource(R.string.action_cancel)) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            viewModel.clearThreadOnly(item.thread.id)
                            pendingClear = null
                        }) { Text("仅删除") }
                        TextButton(onClick = { pendingClear = null }) { Text(stringResource(R.string.action_cancel)) }
                    }
                }
            },
        )
    }

    pendingDeleteGroup?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDeleteGroup = null },
            containerColor = style.surfaceBottom,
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
private fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val style = LocalGlassStyle.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = style.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(action, fontSize = 12.sp, color = style.textSecondary)
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = style.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val style = LocalGlassStyle.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .glass(RoundedCornerShape(23.dp), elevation = 4.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = style.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = style.textPrimary),
            cursorBrush = SolidColor(style.accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = style.textSecondary)
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Text(
                "清除",
                fontSize = 12.sp,
                color = style.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onValueChange("") }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun PartnerCard(friend: Friend, onClick: () -> Unit) {
    val style = LocalGlassStyle.current
    Column(
        modifier = Modifier
            .width(108.dp)
            .glass(RoundedCornerShape(22.dp), elevation = 8.dp)
            .clickable(onClick = onClick),
    ) {
        // 上半部分：渐变头像底 + 大 emoji/图片
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
                .background(
                    Brush.linearGradient(
                        listOf(
                            style.accent.copy(alpha = 0.55f),
                            style.accent2.copy(alpha = 0.45f),
                        )
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            FriendAvatar(avatar = friend.avatar, size = 68.dp)
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = friend.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = style.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = friend.signature.ifBlank { "AI 伙伴" },
                fontSize = 11.sp,
                color = style.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
    val style = LocalGlassStyle.current
    var menuOpen by remember { mutableStateOf(false) }
    val thread = item.thread
    val title = item.title
    val avatar = item.avatar
    val preview = thread.lastMessagePreview?.takeIf { it.isNotBlank() } ?: "还没有消息"
    val hasUnread = thread.unreadCount > 0 && !thread.muted
    val unreadLabel = if (thread.unreadCount > 99) "99+" else thread.unreadCount.toString()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), elevation = 6.dp)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FriendAvatar(avatar = avatar, size = 50.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (thread.pinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "已置顶",
                        tint = style.accent,
                        modifier = Modifier.size(13.dp).padding(end = 3.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.SemiBold,
                    color = style.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatTime(thread.lastMessageAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (thread.muted) {
                    Icon(
                        Icons.Filled.NotificationsOff,
                        contentDescription = "免打扰",
                        tint = style.textSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (thread.unreadCount > 0 && !thread.muted) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 22.dp)
                            .widthIn(min = 22.dp)
                            .background(style.badge, CircleShape)
                            .padding(horizontal = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = unreadLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Text("⋮", style = MaterialTheme.typography.titleLarge, color = style.textSecondary)
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = style.surfaceBottom,
            ) {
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
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
        sameYear && dayDiff == 1 -> "昨天"
        sameYear && dayDiff in 2..6 -> when (then.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "周一"
            Calendar.TUESDAY -> "周二"
            Calendar.WEDNESDAY -> "周三"
            Calendar.THURSDAY -> "周四"
            Calendar.FRIDAY -> "周五"
            Calendar.SATURDAY -> "周六"
            else -> "周日"
        }
        else -> SimpleDateFormat("MM/dd", Locale.getDefault()).format(Date(timestamp))
    }
}
