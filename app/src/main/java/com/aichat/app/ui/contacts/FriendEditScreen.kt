package com.aichat.app.ui.contacts

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.CapabilityStatus
import com.aichat.app.domain.role.RoleDraftKeys
import com.aichat.app.domain.role.RoleProfileField
import com.aichat.app.domain.role.RoleTemplateRegistry
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FriendEditScreen(
    friendId: String?,
    onBack: () -> Unit,
    onCloned: (String) -> Unit = {},
    viewModel: FriendEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var providerMenu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.onImagePicked(uri) }
    val pickRoleModelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri?.scheme == "content") viewModel.onRoleModelPicked(uri) }

    val style = LocalGlassStyle.current
    val title = when {
        state.trialOpen -> "试聊"
        state.previewing -> "角色预览"
        state.isNew -> "新建角色"
        else -> stringResource(R.string.friend_edit)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        com.aichat.app.ui.components.GlassNavBar(
            title = title,
            onBack = {
                when {
                    state.trialOpen -> viewModel.exitTrial()
                    state.previewing -> viewModel.onPreviewingChange(false)
                    else -> onBack()
                }
            },
        )

        if (state.trialOpen) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    RoleTrialSection(
                        state = state,
                        onSend = viewModel::sendTrialMessage,
                        onStop = viewModel::stopTrial,
                        onClear = viewModel::clearTrial,
                        onExit = viewModel::exitTrial,
                    )
                }
                item {
                    // 试聊页也允许快速返回预览检查资料。
                    OutlinedButton(onClick = { viewModel.exitTrial(); viewModel.onPreviewingChange(true) }, modifier = Modifier.fillMaxWidth()) {
                        Text("返回角色预览")
                    }
                }
            }
            return@Column
        }

        if (state.previewing) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    RolePreviewContent(
                        state = state,
                        onExitPreview = { viewModel.onPreviewingChange(false) },
                        onStartTrial = viewModel::startTrial,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { viewModel.onPreviewingChange(false) }, modifier = Modifier.weight(1f)) {
                    Text("继续编辑")
                }
                Button(onClick = viewModel::save, enabled = !state.saving, modifier = Modifier.weight(1f)) {
                    Text(if (state.saving) "保存中…" else stringResource(R.string.friend_save))
                }
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isNew) {
                item {
                    EntryHeader(
                        entry = state.entry,
                        onEntryChange = viewModel::onEntryChange,
                    )
                }
                if (state.entry == RoleCreateEntry.FREE) {
                    item {
                        FreeDescriptionSection(state = state, viewModel = viewModel)
                    }
                }
                if (state.entry == RoleCreateEntry.TEMPLATE) {
                    item {
                        TemplateSection(state = state, onPick = viewModel::requestTemplate)
                    }
                }
            }

            // AI 辅助：新建的「AI 辅助」入口默认展开；其他入口及编辑已有角色时可随时展开使用。
            val aiExpanded = (state.isNew && state.entry == RoleCreateEntry.AI) || state.aiExpanded
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(20.dp), elevation = 3.dp)
                        .padding(14.dp),
                ) {
                    if (!(state.isNew && state.entry == RoleCreateEntry.AI)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.toggleAiPanel() },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (state.isNew) "用 AI 补全或润色当前草稿" else "用 AI 局部补充或润色当前人设",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = style.textPrimary,
                                )
                                Text(
                                    "可选「只补空缺」「只补背景」「润色语气」，建议逐项确认，不覆盖你已填写的内容。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.textSecondary,
                                )
                            }
                            Text(if (state.aiExpanded) "收起" else "展开", style = MaterialTheme.typography.labelLarge, color = style.accent)
                        }
                    }
                    if (aiExpanded) {
                        if (!(state.isNew && state.entry == RoleCreateEntry.AI)) {
                            Spacer(Modifier.height(10.dp))
                        }
                        RoleAiPanel(
                            state = state,
                            onScopeChange = viewModel::onAiScopeChange,
                            onPrepare = viewModel::prepareAiRequest,
                            onCancelPreview = viewModel::cancelAiPreview,
                            onSend = viewModel::sendAiRequest,
                            onCancelGeneration = viewModel::cancelAiGeneration,
                            onAdoptField = viewModel::adoptAiField,
                            onAdoptAll = viewModel::adoptAllAiFields,
                            onDiscard = viewModel::discardAiSuggestion,
                        )
                    }
                }
            }

            // 3D 形象：每个好友可独立绑定本地 VRM；未选择时使用内置人物。
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(20.dp), elevation = 3.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("3D 形象", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                    Text(
                        when {
                            state.pendingRoleModelRef != null -> "已选择新形象，保存资料后生效；取消选择可恢复原形象。"
                            state.roleModelRef != null -> "已绑定本地 VRM 人物；未选择模型或文件缺失时使用内置人物。"
                            state.roleModelMissing -> "原绑定的 3D 人物文件已缺失，将回退为内置人物；可重新选择。"
                            else -> "未绑定本地模型，使用内置默认人物。旧好友不配置模型也可继续聊天。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { pickRoleModelLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.roleModelImporting,
                        ) {
                            if (state.roleModelImporting) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(if (state.roleModelRef != null || state.pendingRoleModelRef != null) "更换 VRM" else "选择 VRM")
                            }
                        }
                        if (state.pendingRoleModelRef != null) {
                            TextButton(onClick = viewModel::onRoleModelCancelPending) { Text("取消选择") }
                        }
                        if (state.pendingRoleModelRef == null && !state.roleModelReset &&
                            (state.roleModelRef != null || state.roleModelMissing)
                        ) {
                            TextButton(onClick = viewModel::onRoleModelReset) { Text("恢复内置") }
                        }
                    }
                    state.roleModelError?.let { message ->
                        Text(message, style = MaterialTheme.typography.labelSmall, color = style.danger)
                    }
                    Text(
                        "仅支持单文件、贴图内嵌的 .vrm（最大 32 MiB）。导入只解析数据，不执行模型内脚本。",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                }
            }

            // 基本资料：昵称必填，其余可留空。
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(if (state.isNew) "基本资料" else "基本资料（留空字段沿用原设定）")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FriendAvatar(avatar = state.avatar, size = 56.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    enabled = !state.isImportingAvatar,
                                ) {
                                    if (state.isImportingAvatar) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(if (state.hasImageAvatar) "更换图片" else "选择图片")
                                    }
                                }
                                if (state.hasImageAvatar) {
                                    TextButton(onClick = viewModel::removeImageAvatar) { Text("移除图片") }
                                }
                            }
                            OutlinedTextField(
                                value = if (state.hasImageAvatar) "" else state.avatar,
                                onValueChange = viewModel::onAvatarChange,
                                enabled = !state.hasImageAvatar,
                                label = { Text("emoji 头像") },
                                placeholder = { Text(if (state.hasImageAvatar) "已使用图片头像" else "🙂") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = glassTextFieldColors(),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = viewModel::onNameChange,
                        label = { Text(stringResource(R.string.friend_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.signature,
                        onValueChange = viewModel::onSignatureChange,
                        label = { Text(stringResource(R.string.friend_signature)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.systemPrompt,
                        onValueChange = viewModel::onSystemPromptChange,
                        label = { Text(stringResource(R.string.friend_system_prompt)) },
                        supportingText = { Text("支持 {{char}}、{{user}} 占位符；可留空由扩展资料组合") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.greeting,
                        onValueChange = viewModel::onGreetingChange,
                        label = { Text(stringResource(R.string.friend_greeting)) },
                        supportingText = { Text("新建好友时作为第一条消息") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
            }

            // 表达与基础人设（沿用旧字段）。
            item { SectionTitle("基础人设与表达") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.callSelf,
                        onValueChange = viewModel::onCallSelfChange,
                        label = { Text("自称") },
                        placeholder = { Text("如：小艾") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.callUser,
                        onValueChange = viewModel::onCallUserChange,
                        label = { Text("对用户的称呼") },
                        placeholder = { Text("如：主人") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = state.speakingStyle,
                    onValueChange = viewModel::onSpeakingStyleChange,
                    label = { Text("交流风格") },
                    placeholder = { Text("如：温柔、简洁、偶尔用颜文字") },
                    minLines = 1,
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                )
            }
            item {
                val replyLengthOptions = com.aichat.app.domain.prompt.PersonaFields.REPLY_LENGTH_OPTIONS
                Text("回复长度", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    replyLengthOptions.forEach { option ->
                        FilterChip(
                            selected = state.replyLength == option,
                            onClick = { viewModel.onReplyLengthChange(option) },
                            label = { Text(option.ifBlank { "默认" }) },
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = state.backgroundStory,
                    onValueChange = viewModel::onBackgroundStoryChange,
                    label = { Text("角色背景简介") },
                    placeholder = { Text("一句话或一段简述；更细的资料见下方分组") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                )
            }

            // 扩展角色资料分组（按需展开）。
            if (state.isNew) {
                item { SectionTitle("角色详细资料（可只填感兴趣的分组）") }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "已填写 ${state.filledFieldCount} 项；点击分组展开/收起，留空即不生效。",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::expandAllGroups) { Text("全部展开") }
                    }
                }
                items(state.profileGroups.size) { index ->
                    val group = state.profileGroups[index]
                    RoleGroupCard(
                        group = group,
                        expanded = group in state.expandedGroups,
                        onToggle = { viewModel.toggleGroup(group) },
                        filledCount = filledCountForGroup(state.profile, group),
                        profile = state.profile,
                        onProfileFieldChange = viewModel::onProfileFieldChange,
                        onRelationshipModeChange = viewModel::onRelationshipModeChange,
                        onAddTag = viewModel::addPersonalityTag,
                        onRemoveTag = viewModel::removePersonalityTag,
                        onTraitChange = viewModel::onTraitChange,
                    )
                }
                item {
                    OutlinedButton(onClick = viewModel::expandAllGroups, modifier = Modifier.fillMaxWidth()) {
                        Text("展开全部角色资料分组")
                    }
                }
            } else {
                // 编辑既有角色：默认折叠，避免旧好友表单过长；按需展开修改。
                item { SectionTitle("扩展角色资料（留空字段沿用原设定）") }
                items(state.profileGroups.size) { index ->
                    val group = state.profileGroups[index]
                    RoleGroupCard(
                        group = group,
                        expanded = group in state.expandedGroups,
                        onToggle = { viewModel.toggleGroup(group) },
                        filledCount = filledCountForGroup(state.profile, group),
                        profile = state.profile,
                        onProfileFieldChange = viewModel::onProfileFieldChange,
                        onRelationshipModeChange = viewModel::onRelationshipModeChange,
                        onAddTag = viewModel::addPersonalityTag,
                        onRemoveTag = viewModel::removePersonalityTag,
                        onTraitChange = viewModel::onTraitChange,
                    )
                }
                item {
                    OutlinedButton(onClick = viewModel::expandAllGroups, modifier = Modifier.fillMaxWidth()) {
                        Text("展开全部角色资料分组")
                    }
                }
            }

            // 角色专属声音
            item { SectionTitle("角色专属声音") }
            item {
                val languageOptions = com.aichat.app.domain.voice.VoiceProfile.LANGUAGE_OPTIONS
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    languageOptions.forEach { (value, label) ->
                        FilterChip(
                            selected = state.ttsLanguage == value,
                            onClick = { viewModel.onTtsLanguageChange(value) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.ttsVoice,
                        onValueChange = viewModel::onTtsVoiceChange,
                        label = { Text("系统音色名（可选）") },
                        placeholder = { Text("留空用系统默认") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.ttsRateText,
                        onValueChange = viewModel::onTtsRateChange,
                        label = { Text("语速") },
                        placeholder = { Text("0.5–2.0，默认 1.0") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("收到回复后自动朗读", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "使用系统语音合成，不承诺接近真人；可在聊天中随时停止",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.textSecondary,
                        )
                    }
                    Switch(checked = state.autoRead, onCheckedChange = viewModel::onAutoReadChange)
                }
            }

            // 角色能力：自由组合。
            item { SectionTitle("角色能力") }
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "关闭能力只隐藏入口并停止使用，不会删除已有记录。模型只列出建议，是否启用由你决定。",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                    state.toggleableCapabilities.forEach { spec ->
                        val enabled = spec.id in state.enabledCapabilities
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(spec.title, style = MaterialTheme.typography.bodyMedium)
                                Text(spec.description, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                            }
                            Switch(checked = enabled, onCheckedChange = { viewModel.toggleCapability(spec.id) })
                        }
                    }
                    if (state.plannedCapabilities.isNotEmpty()) {
                        Text(
                            "尚未开放（当前不显示入口也不调用模型）",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.textSecondary,
                        )
                        Text(
                            state.plannedCapabilities.joinToString("、") { it.title },
                            style = MaterialTheme.typography.labelSmall,
                            color = style.textSecondary,
                        )
                    }
                }
            }

            // 辅导设置（启用知识讲解时展示）。
            if (CapabilityIds.STUDY_EXPLAIN in state.enabledCapabilities) {
                item { SectionTitle("辅导设置（老师参数）") }
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.tutorSubject,
                                onValueChange = viewModel::onTutorSubjectChange,
                                label = { Text("科目") },
                                placeholder = { Text("如：数学 / 英语") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = glassTextFieldColors(),
                            )
                            OutlinedTextField(
                                value = state.tutorLanguage,
                                onValueChange = viewModel::onTutorLanguageChange,
                                label = { Text("讲解语言") },
                                placeholder = { Text("默认") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = glassTextFieldColors(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("难度", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                            com.aichat.app.domain.model.TutorConfig.DIFFICULTY_OPTIONS.forEach { option ->
                                FilterChip(
                                    selected = state.tutorDifficulty == option,
                                    onClick = { viewModel.onTutorDifficultyChange(option) },
                                    label = { Text(option) },
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("每次练习题量", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                            (com.aichat.app.domain.model.TutorConfig.MIN_QUIZ_COUNT..com.aichat.app.domain.model.TutorConfig.MAX_QUIZ_COUNT).forEach { count ->
                                FilterChip(
                                    selected = state.tutorQuizCount == count,
                                    onClick = { viewModel.onTutorQuizCountChange(count) },
                                    label = { Text(count.toString()) },
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("启发式：先提问引导再讲解", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = state.tutorHeuristic, onCheckedChange = viewModel::onTutorHeuristicChange)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("优先提问而不是直接给答案", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = state.tutorPreferQuestions, onCheckedChange = viewModel::onTutorPreferQuestionsChange)
                        }
                    }
                }
            }

            // 问候提示（启用主动问候时展示）。
            if (CapabilityIds.COMPANION_GREETING in state.enabledCapabilities) {
                item { SectionTitle("主动问候提示（本地）") }
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "只作为聊天页快捷提示，点击后填入输入框由你修改再发送；不自动发消息，不调用模型。",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.textSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = state.greetingPromptInput,
                                onValueChange = viewModel::onGreetingPromptInputChange,
                                placeholder = { Text("如：今天过得怎么样？") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = glassTextFieldColors(),
                            )
                            OutlinedButton(onClick = viewModel::addGreetingPrompt, enabled = state.greetingPromptInput.isNotBlank()) {
                                Text("添加")
                            }
                        }
                        state.greetingPrompts.forEach { prompt ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(prompt, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                TextButton(onClick = { viewModel.removeGreetingPrompt(prompt) }) { Text("移除") }
                            }
                        }
                    }
                }
            }

            // 模型渠道与参数
            item { SectionTitle("模型与参数") }
            item {
                val selectedName = state.providers.firstOrNull { it.id == state.providerId }?.name ?: "跟随全局（第一个可用渠道）"
                ExposedDropdownMenuBox(expanded = providerMenu, onExpandedChange = { providerMenu = !providerMenu }) {
                    OutlinedTextField(
                        value = selectedName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.friend_provider)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerMenu) },
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                    ExposedDropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("跟随全局") },
                            onClick = { viewModel.onProviderChange(null); providerMenu = false },
                        )
                        state.providers.forEach { provider ->
                            DropdownMenuItem(
                                text = { Text(provider.name) },
                                onClick = { viewModel.onProviderChange(provider.id); providerMenu = false },
                            )
                        }
                    }
                }
            }
            item {
                val selectedProvider = state.providers.firstOrNull { it.id == state.providerId }
                val modelSuggestions = selectedProvider?.modelIds.orEmpty()
                Column {
                    OutlinedTextField(
                        value = state.model,
                        onValueChange = viewModel::onModelChange,
                        label = { Text(stringResource(R.string.friend_model)) },
                        placeholder = { Text(selectedProvider?.defaultModel ?: "留空则用渠道默认模型") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                    if (modelSuggestions.isNotEmpty()) {
                        Text(
                            text = "从渠道模型列表选择",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.accent,
                            modifier = Modifier.padding(top = 4.dp).clickable { modelMenu = !modelMenu },
                        )
                        if (modelMenu) {
                            modelSuggestions.forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model) },
                                    onClick = { viewModel.onModelChange(model); modelMenu = false },
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.temperatureText,
                        onValueChange = viewModel::onTemperatureChange,
                        label = { Text("温度") },
                        placeholder = { Text("0.8") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.topPText,
                        onValueChange = viewModel::onTopPChange,
                        label = { Text("top_p") },
                        placeholder = { Text("1.0") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                    OutlinedTextField(
                        value = state.maxTokensText,
                        onValueChange = viewModel::onMaxTokensChange,
                        label = { Text("max_tokens") },
                        placeholder = { Text("不限制") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        colors = glassTextFieldColors(),
                    )
                }
            }
            state.errorMessage?.let { message ->
                item { Text(message, color = style.danger, style = MaterialTheme.typography.bodyMedium) }
            }
        }

        if (!state.isNew) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = viewModel::exportConfig, modifier = Modifier.weight(1f)) { Text("导出配置") }
                OutlinedButton(
                    onClick = { viewModel.clone(onCloned = { newId -> onCloned(newId) }) },
                    modifier = Modifier.weight(1f),
                ) { Text("克隆好友") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { viewModel.onPreviewingChange(true) },
                modifier = Modifier.weight(1f),
            ) { Text("预览") }
            Button(
                onClick = viewModel::save,
                enabled = !state.saving,
                modifier = Modifier.weight(1f),
            ) { Text(if (state.saving) "保存中…" else stringResource(R.string.friend_save)) }
        }
    }

    state.templatePrompt?.let { prompt ->
        RoleTemplateDialog(
            prompt = prompt,
            original = state.draft,
            onApply = viewModel::confirmTemplate,
            onDismiss = viewModel::dismissTemplatePrompt,
        )
    }

    state.ai.pending?.let {
        RoleAiPreviewDialog(
            state = state,
            onConfirm = viewModel::sendAiRequest,
            onDismiss = viewModel::cancelAiPreview,
        )
    }

    state.exportedConfig?.let { json ->
        AlertDialog(
            onDismissRequest = viewModel::consumeExportedConfig,
            title = { Text("好友配置（不含 API Key / 聊天 / 记忆）") },
            text = {
                Column {
                    SelectionContainer {
                        Text(json, style = MaterialTheme.typography.bodySmall, maxLines = 12)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::consumeExportedConfig) { Text("关闭") }
            },
        )
    }

    if (state.saved) {
        LaunchedEffect(Unit) { onBack() }
    }
}

@Composable
private fun EntryHeader(entry: RoleCreateEntry, onEntryChange: (RoleCreateEntry) -> Unit) {
    val style = LocalGlassStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "从头创造任何角色：自由写一段话、按表单填写，或让 AI 帮你补全。三种方式可混用，随时切换不会清空已填内容。",
            style = MaterialTheme.typography.bodySmall,
            color = style.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RoleCreateEntry.entries.forEach { option ->
                FilterChip(
                    selected = entry == option,
                    onClick = { onEntryChange(option) },
                    label = { Text(option.label) },
                )
            }
        }
    }
}

@Composable
private fun FreeDescriptionSection(state: FriendEditUiState, viewModel: FriendEditViewModel) {
    val style = LocalGlassStyle.current
    Column(
        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), elevation = 3.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("自由描述", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
        Text(
            "写下你想到的完整设定，原文会原样保存在「自定义设定 → 自由描述」；可以只填昵称，无需调用模型。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
        )
        OutlinedTextField(
            value = state.freeText,
            onValueChange = viewModel::onFreeTextChange,
            placeholder = {
                Text("例如：林晚，25 岁，独立插画师。刚认识时慢热，熟了喜欢吐槽。她养了一只猫，最近在准备第一次个人画展。我们在一次旅行中认识。")
            },
            minLines = 4,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth(),
            colors = glassTextFieldColors(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.applyFreeTextLocalSuggestions() }, enabled = state.freeText.isNotBlank()) {
                Text("填入昵称/关系等")
            }
            OutlinedButton(onClick = { viewModel.onEntryChange(RoleCreateEntry.AI) }) {
                Text("让 AI 补全")
            }
        }
        Text(
            "本地只会按规则尝试提取昵称、职业等基础项；更完整的设定可切到「AI 辅助」生成后再逐项采用。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
        )
    }
}

@Composable
private fun TemplateSection(state: FriendEditUiState, onPick: (String) -> Unit) {
    val style = LocalGlassStyle.current
    Column(
        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), elevation = 3.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("可选模板", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
        Text(
            "模板只提供起点：点击后先预览将应用的人设、开场白与建议能力，确认后才写入草稿；不会影响已有好友。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.templates.forEach { template ->
                FilterChip(
                    selected = state.templateId == template.id,
                    onClick = { onPick(template.id) },
                    label = { Text("${template.avatar} ${template.title}") },
                )
            }
        }
        state.templateId?.let { id ->
            RoleTemplateRegistry.find(id)?.let { t ->
                val planned = RoleTemplateRegistry.plannedTitles(t)
                Text(
                    t.description + if (planned.isNotEmpty()) "（尚未开放：${planned.joinToString("、")}）" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
        }
    }
}
