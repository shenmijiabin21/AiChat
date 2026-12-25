package com.aichat.app.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.aichat.app.R
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    settings: AppSettings = AppSettings(),
    onOpenAppearance: () -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    // 页面可见性写入 ViewModel：前台可见时已读、后台时收到的回复计入未读。
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> viewModel.setVisible(true)
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> viewModel.setVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val messages = state.displayMessages
    var showMembers by remember { mutableStateOf(false) }
    val glass = LocalGlassStyle.current
    val context = LocalContext.current
    val backgroundFile = remember(settings.chatBackground) {
        com.aichat.app.data.background.BackgroundRefs.resolve(context, settings.chatBackground)
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Box(
        Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        // 聊天背景：用户上传的图片铺满并轻微模糊；未设置时透出全局背景。
        if (backgroundFile != null) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = backgroundFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    glass.backdrop.first().copy(alpha = 0.30f),
                                    glass.backdrop.first().copy(alpha = 0.12f),
                                    glass.backdrop.first().copy(alpha = 0.42f),
                                )
                            )
                        ),
                )
            }
        }

        Column(Modifier.fillMaxSize()) {
            ChatTopBar(
                state = state,
                onBack = onBack,
                onOpenMembers = { showMembers = true },
                onOpenAppearance = onOpenAppearance,
            )

            if (state.invalidThread) {
                Text(
                    text = "会话不存在或已被删除",
                    color = glass.danger,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }

            if (state.errorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .glass(RoundedCornerShape(20.dp), elevation = 0.dp)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.errorMessage.orEmpty(),
                        color = glass.danger,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (!state.isGenerating) {
                        Text(
                            text = "重试",
                            color = glass.accent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 12.dp).clickable { viewModel.regenerate() },
                        )
                    }
                }
            }

            // 仅私聊且消息较少时，在顶部展示好友封面（设计图中的角色大图区）。
            val showCover = !state.isGroup && messages.size <= 3 && state.friend != null

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showCover && state.friend != null) {
                    item(key = "cover") {
                        FriendCover(friend = state.friend!!)
                    }
                }
                items(messages, key = { it.id }) { message ->
                    val sender = if (message.senderType == MessageSender.FRIEND) {
                        if (state.isGroup) state.memberById(message.senderFriendId) else state.friend
                    } else null
                    val showTime = shouldShowTime(messages, message)
                    Column {
                        if (showTime) {
                            DayChip(formatDay(message.createdAt))
                        }
                        MessageBubble(
                            message = message,
                            friendAvatar = sender?.avatar ?: "🙂",
                            senderName = if (state.isGroup) sender?.name else null,
                            isStreaming = message.id == state.streamingMessageId,
                            userName = settings.userName.ifBlank { "我" },
                            userAvatar = settings.userAvatar,
                            onRegenerate = viewModel::regenerate,
                            onEdit = { viewModel.startEdit(message) },
                        )
                    }
                }
            }

            ChatInputBar(
                value = state.input,
                editing = state.editingMessageId != null,
                isGroup = state.isGroup,
                members = state.groupMembers,
                onValueChange = viewModel::onInputChange,
                isGenerating = state.isGenerating,
                enabled = !state.invalidThread,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onCancelEdit = viewModel::cancelEdit,
            )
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
private fun ChatTopBar(
    state: ChatUiState,
    onBack: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenAppearance: () -> Unit,
) {
    val glass = LocalGlassStyle.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.aichat.app.ui.GlassBackButton(onBack)
        Spacer(Modifier.width(10.dp))
        val avatar = if (state.isGroup) "👥" else state.friend?.avatar ?: "🙂"
        FriendAvatar(avatar = avatar, size = 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (state.isGroup) (state.groupTitle ?: "群聊") else (state.friend?.name ?: "聊天"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(glass.success, CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (state.isGroup) {
                        "${state.groupMembers.size} 位成员"
                    } else {
                        state.friend?.model?.takeIf { it.isNotBlank() } ?: "在线"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (state.isGroup) {
            com.aichat.app.ui.GlassIconButton(
                onClick = onOpenMembers,
                icon = Icons.Filled.Group,
                contentDescription = "群成员",
            )
            Spacer(Modifier.width(8.dp))
        }
        Box {
            com.aichat.app.ui.GlassIconButton(
                onClick = { menuOpen = true },
                icon = Icons.Filled.MoreVert,
                contentDescription = "更多",
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = glass.surfaceBottom,
            ) {
                DropdownMenuItem(
                    text = { Text("聊天背景与外观") },
                    leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onOpenAppearance()
                    },
                )
            }
        }
    }
}

/** 好友封面：优先展示好友的图片头像，否则用蓝紫渐变 + 角色 emoji 构成封面卡片。 */
@Composable
private fun FriendCover(friend: Friend) {
    val glass = LocalGlassStyle.current
    val context = LocalContext.current
    val file = remember(friend.avatar) {
        AvatarRefs.fileName(friend.avatar)
            ?.let { File(File(context.filesDir, AvatarRefs.DIR), it).takeIf { f -> f.isFile } }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = friend.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF6C6CFF).copy(alpha = 0.86f),
                                Color(0xFF9C6BFF).copy(alpha = 0.72f),
                                Color(0xFF4B4DDB).copy(alpha = 0.82f),
                            )
                        )
                    ),
            )
            // 抽象光晕，营造人像海报的层次感
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        onDrawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                                    center = Offset(w * 0.22f, h * 0.25f),
                                    radius = w * 0.42f,
                                ),
                                radius = w * 0.42f,
                                center = Offset(w * 0.22f, h * 0.25f),
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFFFFB0E0).copy(alpha = 0.34f), Color.Transparent),
                                    center = Offset(w * 0.85f, h * 0.7f),
                                    radius = w * 0.4f,
                                ),
                                radius = w * 0.4f,
                                center = Offset(w * 0.85f, h * 0.7f),
                            )
                        }
                    },
            )
            FriendAvatar(avatar = friend.avatar, size = 108.dp)
        }
        // 底部渐隐到页面背景色，让封面自然过渡到聊天内容
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(56.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, glass.backdrop.first().copy(alpha = 0.85f))
                    )
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Text(
                text = friend.name,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 6f)),
            )
            if (friend.signature.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = friend.signature,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
        }
    }
}

@Composable
private fun DayChip(text: String) {
    val glass = LocalGlassStyle.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = glass.textSecondary,
            modifier = Modifier
                .glass(RoundedCornerShape(12.dp), elevation = 0.dp)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

private fun shouldShowTime(messages: List<Message>, message: Message): Boolean {
    val index = messages.indexOf(message)
    if (index <= 0) return true
    val prev = messages[index - 1]
    return message.createdAt - prev.createdAt > 10 * 60 * 1000L
}

private fun formatDay(timestamp: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "今天"
        sameYear && dayDiff == 1 -> "昨天"
        sameYear -> SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(timestamp))
        else -> SimpleDateFormat("yyyy年M月d日", Locale.getDefault()).format(Date(timestamp))
    }
}

private fun formatClock(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))

@Composable
private fun MessageBubble(
    message: Message,
    friendAvatar: String,
    senderName: String? = null,
    isStreaming: Boolean,
    userName: String,
    userAvatar: String,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var menuOpen by remember { mutableStateOf(false) }
    val isUser = message.senderType == MessageSender.USER
    val glass = LocalGlassStyle.current
    val bubbleShape = RoundedCornerShape(
        topStart = if (isUser) 20.dp else 6.dp,
        topEnd = if (isUser) 6.dp else 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 20.dp,
    )

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!isUser) {
            FriendAvatar(avatar = friendAvatar, size = 34.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            if (senderName != null) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary,
                    modifier = Modifier.padding(start = 6.dp, bottom = 3.dp),
                )
            }
            Box(
                modifier = Modifier
                    .widthIn(max = 292.dp)
                    .then(
                        if (isUser) {
                            // 用户气泡：蓝紫渐变 + 高光边
                            Modifier
                                .clip(bubbleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF4C7BFF), Color(0xFF5B63F5), Color(0xFF7A5CF0)),
                                    ),
                                    bubbleShape,
                                )
                                .border(
                                    1.dp,
                                    Brush.linearGradient(
                                        listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.08f)),
                                    ),
                                    bubbleShape,
                                )
                        } else {
                            Modifier.glass(bubbleShape, strong = true, elevation = 6.dp)
                        }
                    )
                    .clickable { menuOpen = true },
            ) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp)) {
                    if (!message.reasoningContent.isNullOrBlank()) {
                        Text(
                            text = message.reasoningContent,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isUser) Color.White.copy(alpha = 0.85f) else glass.textSecondary,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    if (message.content.isNotEmpty()) {
                        if (isUser) {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                            )
                        } else {
                            MarkdownMessage(
                                content = message.content,
                                textColor = glass.textPrimary,
                                isStreaming = isStreaming,
                            )
                        }
                    }
                    if (isStreaming && message.content.isEmpty()) {
                        Text(
                            text = "正在输入…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isUser) Color.White else glass.textSecondary,
                        )
                    }
                    if (message.status == MessageStatus.ERROR) {
                        Text(
                            text = message.errorMessage ?: "生成失败",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isUser) Color.White else glass.danger,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    if (message.status == MessageStatus.STOPPED) {
                        Text(
                            text = "已停止生成",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) Color.White.copy(alpha = 0.85f) else glass.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    if (message.status == MessageStatus.INTERRUPTED) {
                        Text(
                            text = message.errorMessage ?: "生成被中断，可手动重试",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) Color.White.copy(alpha = 0.85f) else glass.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    // 气泡右下角：时间 + 用户消息已读双勾
                    Row(
                        modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatClock(message.createdAt),
                            fontSize = 10.sp,
                            color = if (isUser) Color.White.copy(alpha = 0.78f) else glass.textSecondary,
                        )
                        if (isUser) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Filled.DoneAll,
                                contentDescription = null,
                                tint = Color(0xFF9FE3FF),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = glass.surfaceBottom,
            ) {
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
            com.aichat.app.ui.components.UserAvatar(
                name = userName,
                avatar = userAvatar,
                size = 34.dp,
            )
        }
    }
}

@Composable
private fun GroupMembersDialog(title: String, members: List<Friend>, onDismiss: () -> Unit) {
    val glass = LocalGlassStyle.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.surfaceBottom,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                members.forEach { member ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FriendAvatar(avatar = member.avatar, size = 32.dp)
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
private fun ChatInputBar(
    value: String,
    editing: Boolean,
    isGroup: Boolean,
    members: List<Friend>,
    onValueChange: (String) -> Unit,
    isGenerating: Boolean,
    enabled: Boolean = true,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onCancelEdit: () -> Unit,
) {
    var mentionMenu by remember { mutableStateOf(false) }
    val glass = LocalGlassStyle.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (editing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "正在编辑消息",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.accent,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancelEdit) { Text("取消") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 回形针入口：群聊时打开 @ 成员选择
            if (isGroup && !isGenerating) {
                Box {
                    com.aichat.app.ui.GlassIconButton(
                        onClick = { mentionMenu = true },
                        icon = Icons.Filled.AttachFile,
                        contentDescription = "提及群成员",
                        enabled = members.isNotEmpty(),
                    )
                    DropdownMenu(
                        expanded = mentionMenu,
                        onDismissRequest = { mentionMenu = false },
                        containerColor = glass.surfaceBottom,
                    ) {
                        members.forEach { member ->
                            DropdownMenuItem(
                                text = { Text("@${member.name}") },
                                leadingIcon = { FriendAvatar(avatar = member.avatar, size = 24.dp) },
                                onClick = {
                                    val prefix = if (value.isBlank() || value.endsWith(" ")) "" else " "
                                    onValueChange("$value$prefix@${member.name} ")
                                    mentionMenu = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .glass(RoundedCornerShape(23.dp), strong = true, elevation = 10.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = !isGenerating,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = glass.textPrimary),
                    cursorBrush = SolidColor(glass.accent),
                    maxLines = 4,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.heightIn(min = 36.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (value.isEmpty()) {
                                Text(
                                    text = when {
                                        editing -> "修改后重新发送…"
                                        isGroup -> "发消息…（@成员 可指定谁回复）"
                                        else -> "输入消息…"
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = glass.textSecondary,
                                    maxLines = 1,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = null,
                    tint = glass.textSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(end = 8.dp).size(20.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            if (isGenerating) {
                // 发送键：蓝紫渐变圆形按钮（停止生成时显示停止图标）
                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFF5B8CFF), Color(0xFF6B5BF5)))),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "停止生成", tint = Color.White)
                }
            } else {
                val sendEnabled = enabled && value.isNotBlank()
                IconButton(
                    onClick = onSend,
                    enabled = sendEnabled,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (sendEnabled) {
                                Brush.linearGradient(listOf(Color(0xFF5B8CFF), Color(0xFF9A7BFF)))
                            } else {
                                Brush.linearGradient(
                                    listOf(glass.textSecondary.copy(alpha = 0.35f), glass.textSecondary.copy(alpha = 0.25f))
                                )
                            }
                        ),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (editing) "重新发送" else "发送",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
