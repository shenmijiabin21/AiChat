package com.aichat.app.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.aichat.app.data.attachment.AttachmentRefs
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.domain.group.GroupMemberReplyStatus
import com.aichat.app.domain.group.GroupMemberRoundState
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageAttachment
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.GlassBackground
import com.aichat.app.ui.theme.blueGlass
import com.aichat.app.ui.theme.liquidGlass
import com.aichat.app.ui.theme.touchGlint
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.RoleTemplateRegistry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    onBack: () -> Unit,
    settings: AppSettings = AppSettings(),
    onOpenAppearance: () -> Unit = {},
    onOpenTopic: (String) -> Unit = {},
    onOpenFriendEdit: (String) -> Unit = {},
    /** 打开角色记录面板：companion（陪伴记录）/ study（学习记录）/ life（生活计划）。 */
    onOpenRolePanel: (panel: String, friendId: String) -> Unit = { _, _ -> },
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    // 页面可见性写入 ViewModel：前台可见时已读、后台时收到的回复计入未读。
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    viewModel.setVisible(true)
                    viewModel.refreshFavorites()
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    viewModel.setVisible(false)
                    viewModel.persistDraft()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.persistDraft()
        }
    }
    val messages = state.displayMessages
    var stage by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(StageMode.Off)
    }
    val showStage = stage != StageMode.Off && !state.isGroup && state.friend != null && !state.invalidThread
    val immersive = showStage && stage == StageMode.Full
    val leaveStage: () -> Unit = {
        if (immersive) {
            stage = StageMode.Half
        } else {
            viewModel.discardPendingRoleModel()
            stage = StageMode.Off
        }
    }
    androidx.activity.compose.BackHandler(enabled = showStage) { leaveStage() }
    var showMembers by remember { mutableStateOf(false) }
    var showTopicMenu by remember { mutableStateOf(false) }
    var showNewTopicDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var pendingDeleteTopic by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    val glass = LocalGlassStyle.current
    val context = LocalContext.current
    // 话题可覆盖独立背景与强调色；未设置时跟随全局。
    val effectiveBackground = state.thread?.backgroundRef?.takeIf { it.isNotBlank() } ?: settings.chatBackground
    val backgroundFile = remember(effectiveBackground) {
        com.aichat.app.data.background.BackgroundRefs.resolve(context, effectiveBackground)
    }
    val effectiveAccent = state.thread?.accentColor?.let { Color(it) } ?: glass.accent

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }
    // 搜索跳转：定位到目标消息（含封面项偏移）。
    val scrollTarget by viewModel.scrollTargetMessageId.collectAsState()
    LaunchedEffect(scrollTarget, messages.size) {
        val target = scrollTarget ?: return@LaunchedEffect
        if (messages.isEmpty()) return@LaunchedEffect
        val index = messages.indexOfFirst { it.id == target }
        if (index >= 0) {
            val offset = if (!state.isGroup && messages.size <= 3 && state.friend != null) 1 else 0
            listState.scrollToItem(index + offset)
            viewModel.consumeScrollTarget()
        }
    }
    // 话题新建成功后跳转。
    val newTopicId by viewModel.newTopicId.collectAsState()
    LaunchedEffect(newTopicId) {
        newTopicId?.let { id ->
            viewModel.consumeNewTopic()
            onOpenTopic(id)
        }
    }

    // 会话导出：生成内容后用 SAF 保存。
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    val exportResult by viewModel.exportResult.collectAsState()
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(pending.second.toByteArray(Charsets.UTF_8)) }
            }
        }
    }
    LaunchedEffect(exportResult) {
        exportResult?.let { result ->
            viewModel.consumeExportResult()
            pendingExport = result
            exportLauncher.launch(result.first)
        }
    }
    // 会话独立背景选择器
    var showThreadTheme by remember { mutableStateOf(false) }
    var pickThreadBackground by remember { mutableStateOf(false) }
    // 图片消息：从相册选图（可多选），压缩去 EXIF 后加入待发送预览。
    val pickImagesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(4)
    ) { uris -> uris.forEach { viewModel.addImage(it) } }
    // 语音输入：点击麦克风时申请录音权限，授权后开始系统语音识别。
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startListening()
        else viewModel.cancelListening()
    }
    val startVoiceInput = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.startListening() else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    // 图片查看器：点击消息气泡里的图片放大查看。
    var previewImage by remember { mutableStateOf<File?>(null) }
    val pickThreadBgLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { bytes ->
                val file = java.io.File(context.filesDir, "${com.aichat.app.data.background.BackgroundRefs.DIR}/thread_${java.util.UUID.randomUUID()}.jpg")
                file.parentFile?.mkdirs()
                file.writeBytes(bytes.readBytes())
                viewModel.setThreadBackground("${com.aichat.app.data.background.BackgroundRefs.DIR}/${file.name}")
            }
        }
    }

    GlassBackground(
        modifier = Modifier.fillMaxSize(),
        image = backgroundFile,
        inheritGlobal = true,
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!immersive) ChatTopBar(
                state = state,
                onBack = if (showStage) leaveStage else onBack,
                onToggleStage = if (state.friend == null || state.invalidThread) null else {
                    {
                        if (showStage) {
                            viewModel.discardPendingRoleModel()
                            stage = StageMode.Off
                        } else {
                            stage = StageMode.Half
                        }
                    }
                },
                showStage = showStage,
                onOpenMembers = { showMembers = true },
                onOpenAppearance = onOpenAppearance,
                onOpenTopics = { showTopicMenu = true },
                onNewTopic = { showNewTopicDialog = true },
                onRename = { showRenameDialog = true },
                onArchive = { viewModel.archiveCurrentTopic() },
                onDeleteTopic = { pendingDeleteTopic = true },
                onOpenFriendEdit = { state.friend?.id?.let(onOpenFriendEdit) },
                onExportMarkdown = { viewModel.exportCurrentThread(com.aichat.app.domain.export.ChatExporter.Format.MARKDOWN) },
                onExportText = { viewModel.exportCurrentThread(com.aichat.app.domain.export.ChatExporter.Format.TEXT) },
                onThreadTheme = { showThreadTheme = true },
                onToggleHistoryImages = { viewModel.setIncludeHistoryImages(it) },
                onOpenBudget = { showBudgetDialog = true },
                onOpenRolePanel = { panel ->
                    state.friend?.id?.let { friendId -> onOpenRolePanel(panel, friendId) }
                },
            )

            if (state.invalidThread) {
                Text(
                    text = "会话不存在或已被删除",
                    color = glass.danger,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }

            // 群聊：无效 @ 或超出本轮人数上限时提示，不静默触发意外调用。
            state.groupMentionNotice?.let { notice ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .glass(RoundedCornerShape(20.dp), elevation = 0.dp)
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = notice,
                        color = glass.textPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (notice.contains("没有找到被 @")) {
                        Text(
                            text = "改为全员",
                            color = glass.accent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clickable { viewModel.sendAsEveryone() }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    Text(
                        text = "关闭",
                        color = glass.textSecondary,
                        modifier = Modifier
                            .clickable { viewModel.dismissGroupMentionNotice() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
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

            // 短私聊保留好友资料，收紧高度以便同时看见第一条回复。
            val showCover = !state.isGroup && messages.size <= 3 && state.friend != null

            if (showStage) {
                androidx.compose.runtime.key(state.friend?.id) {
                    val notice by viewModel.roleModelNotice.collectAsState()
                    RoleStage(
                        modifier = Modifier.weight(1f).fillMaxWidth()
                            .then(if (immersive) Modifier.statusBarsPadding() else Modifier),
                        immersive = immersive,
                        caption = if (immersive) messages.lastOrNull()?.content.orEmpty() else "",
                        modelRef = state.roleModelRef,
                        modelMissing = state.roleModelMissing,
                        pendingModelRef = state.pendingRoleModelRef,
                        outfit = state.roleOutfit,
                        onOutfitSave = viewModel::saveRoleOutfit,
                        friendId = state.friend?.id,
                        onRoleInteraction = viewModel::onRoleInteraction,
                        notice = notice,
                        openModel = viewModel::openRoleModel,
                        onPickModel = viewModel::stageRoleModel,
                        onModelShown = viewModel::confirmRoleModel,
                        onModelFailed = viewModel::rejectRoleModel,
                        onResetModel = viewModel::resetRoleModel,
                        onMode = { mode ->
                            if (mode == StageMode.Off) viewModel.discardPendingRoleModel()
                            stage = mode
                        },
                    )
                }
            }
            LazyColumn(
                state = listState,
                modifier = if (immersive) Modifier.height(0.dp) else Modifier.weight(1f).fillMaxWidth(),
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
                    val roundState = if (state.isGroup && message.senderType == MessageSender.FRIEND) {
                        state.groupRound?.members?.firstOrNull { it.friendId == message.senderFriendId }
                    } else null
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
                            accent = effectiveAccent,
                            versionInfo = versionInfoOf(state, message),
                            isFavorite = state.favoriteIds.containsKey(message.id),
                            isSpeaking = state.isSpeaking && state.streamingMessageId == null,
                            memberRound = roundState,
                            canRetryMember = state.isGroup && message.senderType == MessageSender.FRIEND &&
                                state.groupRound?.let { round ->
                                    round.members.firstOrNull { it.friendId == message.senderFriendId }?.status == GroupMemberReplyStatus.FAILED
                                } == true,
                            onRegenerate = viewModel::regenerate,
                            onEdit = { viewModel.startEdit(message) },
                            onQuote = { viewModel.setReplyTo(message) },
                            onFavorite = { viewModel.toggleFavorite(message) },
                            onSwitchVariant = { direction -> viewModel.switchVariant(message.id, direction) },
                            onSpeak = { viewModel.speakMessage(message) },
                            onStopSpeak = { viewModel.stopSpeaking() },
                            onRetryMember = { message.senderFriendId?.let(viewModel::retryGroupMember) },
                            onSkipMember = { message.senderFriendId?.let(viewModel::skipGroupMember) },
                            onOpenImage = { ref -> previewImage = AttachmentRefs.fileName(ref)?.let { File(File(context.filesDir, AttachmentRefs.DIR), it) } },
                        )
                        // 互动卡片：挂载在消息下方，可操作状态由能力/消息版本/处理状态门控。
                        if (message.cards.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = if (message.isUser) 0.dp else 42.dp, top = 4.dp),
                                horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
                            ) {
                                val cardActions = remember(viewModel) {
                                    MessageCardActions(
                                        onSubmitQuiz = viewModel::submitQuizChoice,
                                        onSubmitQuizMulti = viewModel::submitQuizMulti,
                                        onSubmitShort = viewModel::submitShortAnswer,
                                        onCorrectShort = viewModel::correctShortAnswer,
                                        onEvaluateShortAi = viewModel::evaluateShortAnswerWithAi,
                                        onConfirmMood = viewModel::confirmMood,
                                        onConfirmEvent = viewModel::confirmEvent,
                                        onConfirmTodo = viewModel::confirmTodo,
                                        onConfirmReminder = viewModel::confirmReminder,
                                        onDismissProposal = viewModel::dismissProposal,
                                    )
                                }
                                message.cards.forEach { card ->
                                    MessageCardView(
                                        card = card,
                                        gate = viewModel.cardGate(card),
                                        actions = cardActions,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 群聊本轮进度：各成员回答中/已完成/失败/跳过，可单独重试或跳过失败成员。
            if (state.isGroup && state.groupRound != null) {
                GroupRoundBar(
                    round = state.groupRound!!,
                    members = state.groupMembers,
                    onRetry = viewModel::retryGroupMember,
                    onSkip = viewModel::skipGroupMember,
                )
            }

            state.replyTo?.let { quoted ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(3.dp, 34.dp)
                            .background(effectiveAccent, RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "引用回复",
                            style = MaterialTheme.typography.labelSmall,
                            color = effectiveAccent,
                        )
                        Text(
                            quoted.content.take(60),
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        "取消",
                        style = MaterialTheme.typography.labelMedium,
                        color = glass.accent,
                        modifier = Modifier
                            .clickable { viewModel.setReplyTo(null) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }

            // 待发送图片预览：可逐张移除。
            if (state.pendingAttachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.pendingAttachments.forEach { pending ->
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .glass(RoundedCornerShape(14.dp), elevation = 2.dp),
                        ) {
                            val file = remember(pending.filePath) {
                                AttachmentRefs.fileName(pending.filePath)?.let { File(File(context.filesDir, AttachmentRefs.DIR), it) }
                            }
                            AsyncImage(
                                model = file,
                                contentDescription = "待发送图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable { viewModel.removePendingImage(pending.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "移除图片", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            // 本轮参考（P6-02）：展示本轮将带入请求的资料，可单次移除某条；只在主私聊/共享话题有资料时出现。
            val activeReferences = state.references.filter { it.id !in state.excludedReferenceIds }
            if (!state.isGroup && activeReferences.isNotEmpty() && !state.isGenerating) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "本轮参考",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSecondary,
                    )
                    activeReferences.forEach { ref ->
                        Row(
                            Modifier.glass(CircleShape, elevation = 1.dp)
                                .clickable { viewModel.excludeReference(ref.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${ref.category}：${ref.label.take(16)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textPrimary,
                            )
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "本次不参考",
                                tint = glass.textSecondary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }

            // 角色能力快捷入口：仅私聊且好友启用了对应已实现能力时显示；点击只填入提示，不自动发送。
            val quickActions = if (state.isGroup) emptyList() else {
                com.aichat.app.domain.role.RoleQuickActions.forEnabled(state.enabledCapabilities)
            }
            val canUseGreeting = !state.isGroup && com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(
                state.enabledCapabilities, com.aichat.app.domain.role.CapabilityIds.COMPANION_GREETING,
            )
            val greetingSuggestions = if (canUseGreeting) state.greetingPrompts else emptyList()
            if (!immersive && (quickActions.isNotEmpty() || greetingSuggestions.isNotEmpty()) && !state.isGenerating) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickActions.forEach { action ->
                        val icon = when (action.capabilityId) {
                            CapabilityIds.COMPANION_MOOD_JOURNAL -> Icons.Filled.Favorite
                            CapabilityIds.COMPANION_IMPORTANT_EVENTS -> Icons.Filled.BookmarkBorder
                            CapabilityIds.STUDY_EXPLAIN, CapabilityIds.STUDY_QUIZ,
                            CapabilityIds.STUDY_PROGRESS -> Icons.Filled.School
                            else -> Icons.Filled.Checklist
                        }
                        Row(
                            Modifier.glass(CircleShape, elevation = 2.dp).touchGlint()
                                .clickable { viewModel.applyQuickAction(action, action.focus) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(icon, contentDescription = null, tint = glass.accent, modifier = Modifier.size(16.dp))
                            Text(action.label, style = MaterialTheme.typography.labelLarge, color = glass.textPrimary)
                        }
                    }
                    // 用户设置的问候提示：只填入输入框（替换当前草稿），不自动发送。
                    greetingSuggestions.forEach { prompt ->
                        Text(
                            text = "👋 ${prompt.take(12)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textPrimary,
                            modifier = Modifier
                                .glass(CircleShape, elevation = 2.dp).touchGlint()
                                .clickable { viewModel.applyGreetingPrompt(prompt) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            ChatInputBar(
                value = state.input,
                accent = effectiveAccent,
                editing = state.editingMessageId != null,
                isGroup = state.isGroup,
                members = state.groupMembers,
                onValueChange = viewModel::onInputChange,
                isGenerating = state.isGenerating,
                isListening = state.isListening,
                isSpeaking = state.isSpeaking,
                hasPendingImages = state.pendingAttachments.isNotEmpty(),
                enabled = !state.invalidThread,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onCancelEdit = viewModel::cancelEdit,
                onPickImage = {
                    pickImagesLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onStartVoice = startVoiceInput,
                onCancelVoice = viewModel::cancelListening,
                onStopSpeak = viewModel::stopSpeaking,
            )
        }
    }

    // 图片大图查看：点击消息里的图片弹出，点击任意处关闭。
    previewImage?.let { file ->
        if (file.isFile) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f))
                    .clickable { previewImage = null },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = file,
                    contentDescription = "查看图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                )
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

    if (showTopicMenu) {
        TopicSheetDialog(
            isTopic = state.thread?.isTopic == true,
            parentThreadId = state.thread?.let { it.parentThreadId ?: it.id },
            currentThreadId = state.threadId,
            topics = state.topics,
            shareMemories = state.thread?.shareMemories ?: true,
            onOpenTopic = { id ->
                showTopicMenu = false
                if (id != state.threadId) onOpenTopic(id)
            },
            onNewTopic = {
                showTopicMenu = false
                showNewTopicDialog = true
            },
            onBackToPrimary = {
                showTopicMenu = false
                state.thread?.let { t ->
                    val primary = t.parentThreadId
                    if (primary != null && primary != state.threadId) onOpenTopic(primary)
                }
            },
            onToggleShareMemories = { viewModel.setShareMemories(it) },
            onDismiss = { showTopicMenu = false },
        )
    }

    if (showNewTopicDialog) {
        TopicNameDialog(
            title = "新建话题",
            initial = "",
            confirmLabel = "创建",
            onConfirm = { name ->
                viewModel.createTopic(name.ifBlank { "新话题" })
                showNewTopicDialog = false
            },
            onDismiss = { showNewTopicDialog = false },
        )
    }

    if (showRenameDialog) {
        TopicNameDialog(
            title = "重命名话题",
            initial = state.thread?.title.orEmpty(),
            confirmLabel = "保存",
            onConfirm = { name ->
                viewModel.renameCurrentThread(name)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (pendingDeleteTopic) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDeleteTopic = false },
            containerColor = glass.surfaceBottom,
            title = { Text("删除话题") },
            text = { Text("删除「${state.thread?.title ?: "话题"}」及其全部消息，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteTopic = false
                    viewModel.deleteCurrentTopic(onDone = onBack)
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTopic = false }) { Text("取消") }
            },
        )
    }

    if (showThreadTheme) {
        val accentChoices = listOf(
            null to "跟随全局",
            0xFF5B8CFF.toInt() to "蓝色",
            0xFF9A7BFF.toInt() to "紫色",
            0xFF4DB6AC.toInt() to "青色",
            0xFFFF8A65.toInt() to "橙色",
            0xFFE57373.toInt() to "红色",
        )
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showThreadTheme = false },
            containerColor = glass.surfaceBottom,
            title = { Text("本会话主题") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("独立背景", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "选择背景图",
                            color = glass.accent,
                            modifier = Modifier
                                .glass(RoundedCornerShape(14.dp), strong = true, elevation = 0.dp)
                                .clickable {
                                    pickThreadBackground = true
                                    showThreadTheme = false
                                    pickThreadBgLauncher.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        if (!state.thread?.backgroundRef.isNullOrBlank()) {
                            Text(
                                "恢复跟随全局",
                                color = glass.textSecondary,
                                modifier = Modifier
                                    .glass(RoundedCornerShape(14.dp), strong = true, elevation = 0.dp)
                                    .clickable {
                                        viewModel.setThreadBackground(null)
                                        showThreadTheme = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Text("强调色", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        accentChoices.forEach { (value, label) ->
                            val selected = state.thread?.accentColor == value
                            Text(
                                label,
                                color = glass.textPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier
                                    .glass(RoundedCornerShape(14.dp), strong = true, elevation = 0.dp)
                                    .then(
                                        if (selected) {
                                            val swatch = value?.let { Color(it) } ?: glass.accent
                                            Modifier.background(swatch.copy(alpha = .19f))
                                                .border(1.5.dp, swatch, RoundedCornerShape(14.dp))
                                        } else Modifier
                                    )
                                    .clickable {
                                        viewModel.setThreadAccent(value)
                                        showThreadTheme = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThreadTheme = false }) { Text("关闭") } },
        )
    }

    // 群聊每轮回复人数预算（模型调用次数）。
    if (showBudgetDialog) {
        val current = state.maxReplyPerRound ?: com.aichat.app.domain.group.GroupReplyOrchestrator.DEFAULT_MAX_REPLY_PER_ROUND
        val options = listOf(1, 2, 3, 4, 6, 8)
        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            containerColor = glass.surfaceBottom,
            title = { Text("每轮最多回复人数") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "群聊每轮会按此人数上限调用模型（@成员 时只算被 @ 的成员），超出上限的成员本轮不回复。",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll( rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        options.forEach { option ->
                            val selected = current == option
                            Text(
                                text = option.toString(),
                                color = if (selected) glass.onAccent else glass.textPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier
                                    .glass(RoundedCornerShape(14.dp), strong = true, elevation = 0.dp)
                                    .then(if (selected) Modifier.background(glass.accent, RoundedCornerShape(14.dp)) else Modifier)
                                    .clickable {
                                        viewModel.setGroupMaxReply(option)
                                        showBudgetDialog = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBudgetDialog = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun TopicNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalGlassStyle.current
    var draft by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.surfaceBottom,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("话题名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(draft.trim()) }, enabled = draft.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun TopicSheetDialog(
    isTopic: Boolean,
    parentThreadId: String?,
    currentThreadId: String,
    topics: List<com.aichat.app.domain.model.ChatThread>,
    shareMemories: Boolean,
    onOpenTopic: (String) -> Unit,
    onNewTopic: () -> Unit,
    onBackToPrimary: () -> Unit,
    onToggleShareMemories: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalGlassStyle.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.surfaceBottom,
        title = { Text("独立话题") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isTopic && parentThreadId != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onBackToPrimary)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null, tint = glass.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("返回好友主私聊", color = glass.accent)
                    }
                }
                if (topics.isEmpty()) {
                    Text("还没有独立话题。话题拥有单独的历史、摘要与草稿。", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                } else {
                    Text("话题列表", style = MaterialTheme.typography.labelLarge, color = glass.textSecondary)
                    topics.forEach { topic ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenTopic(topic.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = topic.title?.takeIf { it.isNotBlank() } ?: "话题",
                                modifier = Modifier.weight(1f),
                                color = if (topic.id == currentThreadId) glass.accent else glass.textPrimary,
                            )
                            if (topic.archived) {
                                Text("已归档", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                            }
                        }
                    }
                }
                if (isTopic) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("共享好友记忆", modifier = Modifier.weight(1f), color = glass.textPrimary)
                        androidx.compose.material3.Switch(checked = shareMemories, onCheckedChange = onToggleShareMemories)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onNewTopic) { Text("新建话题") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun ChatTopBar(
    state: ChatUiState,
    onToggleStage: (() -> Unit)?,
    showStage: Boolean,
    onBack: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenTopics: () -> Unit = {},
    onNewTopic: () -> Unit = {},
    onRename: () -> Unit = {},
    onArchive: () -> Unit = {},
    onDeleteTopic: () -> Unit = {},
    onOpenFriendEdit: () -> Unit = {},
    onExportMarkdown: () -> Unit = {},
    onExportText: () -> Unit = {},
    onThreadTheme: () -> Unit = {},
    onToggleHistoryImages: (Boolean) -> Unit = {},
    onOpenBudget: () -> Unit = {},
    onOpenRolePanel: (String) -> Unit = {},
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
            val title = when {
                state.isGroup -> state.groupTitle ?: "群聊"
                state.thread?.isTopic == true -> state.thread.title?.takeIf { it.isNotBlank() } ?: "话题"
                else -> state.friend?.name ?: "聊天"
            }
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = when {
                state.isGroup -> "${state.groupMembers.size} 位成员"
                state.thread?.isTopic == true -> listOfNotNull(state.friend?.name, state.thread.archived.takeIf { it }?.let { "已归档" }, "话题")
                    .joinToString(" · ")
                else -> listOfNotNull(
                    RoleTemplateRegistry.titleOf(state.friend?.templateId),
                    state.friend?.model?.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank { state.friend?.signature.orEmpty() }
            }
            if (subtitle.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
                icon = Icons.Filled.MoreHoriz,
                contentDescription = "更多",
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = glass.surfaceBottom,
            ) {
                if (!state.isGroup) {
                    if (onToggleStage != null) {
                        DropdownMenuItem(
                            text = { Text(if (showStage) "关闭 3D 角色" else "3D 角色体验") },
                            onClick = {
                                menuOpen = false
                                onToggleStage()
                            },
                        )
                    }
                    // 角色记录面板入口：仅当好友启用了对应能力时显示。
                    val caps = state.enabledCapabilities
                    if (com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.COMPANION_MOOD_JOURNAL) ||
                        com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.COMPANION_IMPORTANT_EVENTS) ||
                        com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.COMPANION_GREETING)
                    ) {
                        DropdownMenuItem(
                            text = { Text("陪伴记录") },
                            leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpenRolePanel("companion")
                            },
                        )
                    }
                    if (com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.STUDY_QUIZ) ||
                        com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.STUDY_PROGRESS)
                    ) {
                        DropdownMenuItem(
                            text = { Text("学习记录") },
                            leadingIcon = { Icon(Icons.Filled.School, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpenRolePanel("study")
                            },
                        )
                    }
                    if (com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.LIFE_TODO) ||
                        com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.LIFE_REMINDER) ||
                        com.aichat.app.domain.role.RoleCapabilityPolicy.canUse(caps, com.aichat.app.domain.role.CapabilityIds.LIFE_PLAN)
                    ) {
                        DropdownMenuItem(
                            text = { Text("生活计划") },
                            leadingIcon = { Icon(Icons.Filled.Checklist, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpenRolePanel("life")
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (state.thread?.isTopic == true) "返回好友主私聊" else "独立话题") },
                        leadingIcon = { Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onOpenTopics()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("新建话题") },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onNewTopic()
                        },
                    )
                    if (state.thread?.isTopic == true) {
                        DropdownMenuItem(
                            text = { Text("重命名话题") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (state.thread.archived) "取消归档" else "归档话题") },
                            leadingIcon = { Icon(Icons.Filled.Archive, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onArchive()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除话题") },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onDeleteTopic()
                            },
                        )
                    } else if (state.friend != null) {
                        DropdownMenuItem(
                            text = { Text("编辑好友资料") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpenFriendEdit()
                            },
                        )
                    }
                }
                DropdownMenuItem(
                    text = { Text("本会话主题") },
                    leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onThreadTheme()
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (state.includeHistoryImages) "历史图片：参与上下文（点击关闭）" else "历史图片：仅当前消息（点击开启）") },
                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onToggleHistoryImages(!state.includeHistoryImages)
                    },
                )
                if (state.isGroup) {
                    DropdownMenuItem(
                        text = { Text("每轮最多回复人数：${state.maxReplyPerRound ?: com.aichat.app.domain.group.GroupReplyOrchestrator.DEFAULT_MAX_REPLY_PER_ROUND}") },
                        leadingIcon = { Icon(Icons.Filled.Group, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onOpenBudget()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("导出为 Markdown") },
                    leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onExportMarkdown()
                    },
                )
                DropdownMenuItem(
                    text = { Text("导出为纯文本") },
                    leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onExportText()
                    },
                )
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

private fun versionInfoOf(state: ChatUiState, message: Message): MessageVersionInfo? {
    val key = versionKey(message)
    return state.versionsByGroup[key]?.takeIf { it.activeMessageId == message.id }
}

@Composable
private fun FriendCover(friend: Friend) {
    val glass = LocalGlassStyle.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
            .glass(RoundedCornerShape(24.dp), elevation = 4.dp)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FriendAvatar(avatar = friend.avatar, size = 64.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(friend.name, style = MaterialTheme.typography.titleMedium, color = glass.textPrimary)
            if (friend.signature.isNotBlank()) {
                Text(friend.signature, style = MaterialTheme.typography.bodyMedium, color = glass.textSecondary)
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
    accent: Color = LocalGlassStyle.current.accent,
    versionInfo: MessageVersionInfo? = null,
    isFavorite: Boolean = false,
    isSpeaking: Boolean = false,
    memberRound: GroupMemberRoundState? = null,
    canRetryMember: Boolean = false,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onQuote: () -> Unit = {},
    onFavorite: () -> Unit = {},
    onSwitchVariant: (Int) -> Unit = {},
    onSpeak: () -> Unit = {},
    onStopSpeak: () -> Unit = {},
    onRetryMember: () -> Unit = {},
    onSkipMember: () -> Unit = {},
    onOpenImage: (String) -> Unit = {},
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var menuOpen by remember { mutableStateOf(false) }
    val isUser = message.senderType == MessageSender.USER
    val glass = LocalGlassStyle.current
    val context = LocalContext.current
    val bubbleShape = RoundedCornerShape(20.dp)

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!isUser) {
            FriendAvatar(avatar = friendAvatar, size = 34.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        ) {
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
                            Modifier.blueGlass(bubbleShape, accent)
                        } else {
                            Modifier.glass(bubbleShape, strong = true, elevation = 4.dp)
                        }
                    )
                    .clickable { menuOpen = true },
            ) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp)) {
                    // 图片附件：最多两列排列，点击放大查看；文件缺失显示占位。
                    if (message.attachments.isNotEmpty()) {
                        AttachmentGrid(
                            attachments = message.attachments,
                            onOpenImage = onOpenImage,
                        )
                        if (message.content.isNotEmpty()) Spacer(Modifier.height(6.dp))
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
                            text = "正在输入中…",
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
                    // 群聊成员失败：提供单独重试 / 跳过，不重跑整轮。
                    if (memberRound?.status == GroupMemberReplyStatus.FAILED) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = memberRound.errorMessage ?: "该成员回复失败",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.danger,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (canRetryMember) {
                                Text(
                                    text = "单独重试",
                                    color = glass.accent,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clickable { onRetryMember() }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                                Text(
                                    text = "跳过",
                                    color = glass.textSecondary,
                                    modifier = Modifier
                                        .clickable { onSkipMember() }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (memberRound?.status == GroupMemberReplyStatus.SKIPPED) {
                        Text(
                            text = "已跳过该成员",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    // 气泡右下角：时间 + 用户消息已读双勾 + 收藏标记
                    Row(
                        modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isFavorite) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = "已收藏",
                                tint = if (isUser) Color(0xFFFFE082) else Color(0xFFFFC107),
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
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
                    if (message.quoteMessageId != null) {
                        Text(
                            text = "↩ 引用回复",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) Color.White.copy(alpha = 0.75f) else glass.textSecondary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            if (versionInfo != null) {
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "◀",
                        fontSize = 12.sp,
                        color = if (versionInfo.activeIndex > 1) accent else glass.textSecondary.copy(alpha = 0.4f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = versionInfo.activeIndex > 1) { onSwitchVariant(-1) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    Text(
                        text = "${versionInfo.activeIndex}/${versionInfo.total}",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.textSecondary,
                    )
                    Text(
                        text = "▶",
                        fontSize = 12.sp,
                        color = if (versionInfo.activeIndex < versionInfo.total) accent else glass.textSecondary.copy(alpha = 0.4f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = versionInfo.activeIndex < versionInfo.total) { onSwitchVariant(1) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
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
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "取消收藏" else "收藏") },
                    leadingIcon = {
                        Icon(
                            if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onFavorite()
                    },
                )
                DropdownMenuItem(
                    text = { Text("引用回复") },
                    leadingIcon = { Icon(Icons.Filled.Reply, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onQuote()
                    },
                )
                if (!isUser && message.content.isNotBlank() && message.status != MessageStatus.STREAMING) {
                    DropdownMenuItem(
                        text = { Text(if (isSpeaking) "停止朗读" else "朗读") },
                        leadingIcon = { Icon(Icons.Filled.VolumeUp, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            if (isSpeaking) onStopSpeak() else onSpeak()
                        },
                    )
                }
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
    accent: Color,
    editing: Boolean,
    isGroup: Boolean,
    members: List<Friend>,
    onValueChange: (String) -> Unit,
    isGenerating: Boolean,
    isListening: Boolean = false,
    isSpeaking: Boolean = false,
    hasPendingImages: Boolean = false,
    enabled: Boolean = true,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onCancelEdit: () -> Unit,
    onPickImage: () -> Unit = {},
    onStartVoice: () -> Unit = {},
    onCancelVoice: () -> Unit = {},
    onStopSpeak: () -> Unit = {},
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
        // 朗读状态提示条：正在朗读时提供停止按钮。
        if (isSpeaking) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = glass.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "正在朗读…",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.accent,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onStopSpeak) { Text("停止朗读") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .liquidGlass(radius = 30.dp, elevation = 10.dp)
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 图片入口：选择图片（最多 4 张），发送前预览可移除。
            if (!isGenerating && !editing) {
                IconButton(
                    onClick = onPickImage,
                    modifier = Modifier.size(42.dp).glass(CircleShape, elevation = 1.dp).touchGlint(),
                ) {
                    Icon(Icons.Filled.Add, "添加图片", tint = if (hasPendingImages) accent else glass.textPrimary)
                }
                Spacer(Modifier.width(5.dp))
            }
            // 群聊 @ 成员入口：稳定绑定成员 id，同名/长名按最长匹配。
            if (isGroup && !isGenerating) {
                Box {
                    IconButton(
                        onClick = { mentionMenu = true },
                        enabled = members.isNotEmpty(),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(Icons.Filled.AlternateEmail, "提及群成员", tint = glass.textPrimary, modifier = Modifier.size(20.dp))
                    }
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
                Spacer(Modifier.width(3.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(glass.surfaceBottom.copy(alpha = if (glass.isDark) .68f else .57f))
                    .border(1.dp, glass.border, RoundedCornerShape(22.dp))
                    .padding(horizontal = 3.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = !isGenerating,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = glass.textPrimary),
                    cursorBrush = SolidColor(accent),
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
                                        isListening -> "正在聆听…"
                                        editing -> "修改后重新发送…"
                                        isGroup -> "发消息…（@成员 可指定谁回复）"
                                        else -> "发消息…"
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
                // 语音输入：点击开始识别，识别中点击可取消。
                IconButton(
                    onClick = { if (isListening) onCancelVoice() else onStartVoice() },
                    enabled = !isGenerating && !editing,
                    modifier = Modifier.size(36.dp),
                ) {
                    if (isListening) {
                        Icon(
                            Icons.Filled.Stop,
                            contentDescription = "取消语音输入",
                            tint = glass.danger,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = "语音输入",
                            tint = glass.textSecondary.copy(alpha = 0.75f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(5.dp))
            val canSend = enabled && (value.isNotBlank() || hasPendingImages)
            val active = isGenerating || canSend
            IconButton(
                onClick = if (isGenerating) onStop else onSend,
                enabled = active,
                modifier = Modifier.size(44.dp).then(
                    if (active) Modifier.blueGlass(CircleShape, accent).touchGlint()
                    else Modifier.glass(CircleShape, elevation = 0.dp),
                ),
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                    contentDescription = when {
                        isGenerating -> "停止生成"
                        editing -> "重新发送"
                        else -> "发送"
                    },
                    tint = if (active) Color.White else glass.textSecondary,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

/** 消息里的图片附件网格：1 张单列，2–4 张两列；点击放大查看。 */
@Composable
private fun AttachmentGrid(
    attachments: List<MessageAttachment>,
    onOpenImage: (String) -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalGlassStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        attachments.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowItems.forEach { attachment ->
                    val file = remember(attachment.filePath) {
                        AttachmentRefs.fileName(attachment.filePath)?.let { File(File(context.filesDir, AttachmentRefs.DIR), it) }
                    }
                    Box(
                        modifier = Modifier
                            .size(if (attachments.size == 1) 190.dp else 118.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(glass.surfaceTop.copy(alpha = 0.4f))
                            .clickable(enabled = file?.isFile == true) { onOpenImage(attachment.filePath) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (file != null && file.isFile) {
                            AsyncImage(
                                model = file,
                                contentDescription = "图片消息",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                "图片已清理",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 群聊本轮进度条：展示各成员状态与用量汇总，失败/跳过的成员可单独重试。 */
@Composable
private fun GroupRoundBar(
    round: com.aichat.app.domain.group.GroupRoundSummary,
    members: List<Friend>,
    onRetry: (String) -> Unit,
    onSkip: (String) -> Unit,
) {
    val glass = LocalGlassStyle.current
    val nameById = members.associate { it.id to it.name }
    val usage = if (round.hasAnyUsage) {
        "用量：输入 ${round.totalPromptTokens} / 输出 ${round.totalCompletionTokens} tokens（部分成员未报告）"
    } else {
        "用量：未知"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "本轮群聊：完成 ${round.completedCount} · 失败 ${round.failedCount} · 跳过 ${round.skippedCount}" +
                if (round.pendingCount + round.streamingCount > 0) " · 进行中 ${round.pendingCount + round.streamingCount}" else "",
            style = MaterialTheme.typography.labelMedium,
            color = glass.textPrimary,
        )
        round.members.forEach { member ->
            val name = nameById[member.friendId] ?: "成员"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(name, style = MaterialTheme.typography.labelSmall, color = glass.textPrimary, modifier = Modifier.weight(1f))
                when (member.status) {
                    GroupMemberReplyStatus.COMPLETED -> {
                        val tokens = if (member.hasUsage) " · ${member.promptTokens ?: 0}/${member.completionTokens ?: 0} tok" else ""
                        Text("已完成$tokens", style = MaterialTheme.typography.labelSmall, color = glass.success)
                    }
                    GroupMemberReplyStatus.STREAMING -> Text("回复中…", style = MaterialTheme.typography.labelSmall, color = glass.accent)
                    GroupMemberReplyStatus.PENDING -> Text("未开始", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                    GroupMemberReplyStatus.FAILED -> {
                        Text("失败", style = MaterialTheme.typography.labelSmall, color = glass.danger)
                        Text(
                            "重试",
                            color = glass.accent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { onRetry(member.friendId) }.padding(horizontal = 4.dp),
                        )
                        Text(
                            "跳过",
                            color = glass.textSecondary,
                            modifier = Modifier.clickable { onSkip(member.friendId) }.padding(horizontal = 4.dp),
                        )
                    }
                    GroupMemberReplyStatus.SKIPPED -> {
                        Text("已跳过", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                        Text(
                            "重试",
                            color = glass.accent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { onRetry(member.friendId) }.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
        Text(usage, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
    }
}
