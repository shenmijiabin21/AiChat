package com.aichat.app.ui.contacts

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import androidx.compose.foundation.shape.RoundedCornerShape
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors
import com.aichat.app.ui.components.FriendAvatar

@OptIn(ExperimentalMaterial3Api::class)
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

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        com.aichat.app.ui.components.GlassNavBar(
            title = if (state.isNew) stringResource(R.string.friend_add) else stringResource(R.string.friend_edit),
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
                if (state.isNew) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("角色模板", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "模板只提供初始人设与建议能力，可自由修改；不会影响已有好友。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.templates.forEach { template ->
                                    val selected = state.templateId == template.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.applyTemplate(template.id) },
                                        label = { Text("${template.avatar} ${template.title}") },
                                    )
                                }
                            }
                            state.templateId?.let { id ->
                                com.aichat.app.domain.role.RoleTemplateRegistry.find(id)?.let { t ->
                                    val planned = com.aichat.app.domain.role.RoleTemplateRegistry.plannedTitles(t)
                                    Text(
                                        text = t.description + if (planned.isNotEmpty()) "（尚未开放：${planned.joinToString("、")}）" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                item {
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
                }
                item {
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = viewModel::onNameChange,
                        label = { Text(stringResource(R.string.friend_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
                    OutlinedTextField(
                        value = state.signature,
                        onValueChange = viewModel::onSignatureChange,
                        label = { Text(stringResource(R.string.friend_signature)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
                    OutlinedTextField(
                        value = state.systemPrompt,
                        onValueChange = viewModel::onSystemPromptChange,
                        label = { Text(stringResource(R.string.friend_system_prompt)) },
                        supportingText = { Text("支持 {{char}}、{{user}} 占位符") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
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
                item {
                    Text("角色设定（可视化）", style = MaterialTheme.typography.labelLarge)
                }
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
                    Text("回复长度", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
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
                        label = { Text("角色背景") },
                        placeholder = { Text("角色的身份、经历、世界设定等") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
                    Text("角色专属声音", style = MaterialTheme.typography.labelLarge)
                }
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = state.autoRead,
                            onCheckedChange = viewModel::onAutoReadChange,
                        )
                    }
                }
                item {
                    Text("角色能力", style = MaterialTheme.typography.labelLarge)
                }
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "关闭能力只隐藏入口并停止使用，不会删除已有记录。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    Text(
                                        spec.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                androidx.compose.material3.Switch(
                                    checked = enabled,
                                    onCheckedChange = { viewModel.toggleCapability(spec.id) },
                                )
                            }
                        }
                        if (state.plannedCapabilities.isNotEmpty()) {
                            Text(
                                "尚未开放（v0.6.0 实现，当前不显示入口也不调用模型）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                state.plannedCapabilities.joinToString("、") { it.title },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                // 辅导老师：教学设置（保存在 study.explain 的 configJson，不包含学习记录）
                if (com.aichat.app.domain.role.CapabilityIds.STUDY_EXPLAIN in state.enabledCapabilities) {
                    item { Text("辅导设置（老师参数）", style = MaterialTheme.typography.labelLarge) }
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
                                Text("难度", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                com.aichat.app.domain.model.TutorConfig.DIFFICULTY_OPTIONS.forEach { option ->
                                    FilterChip(
                                        selected = state.tutorDifficulty == option,
                                        onClick = { viewModel.onTutorDifficultyChange(option) },
                                        label = { Text(option) },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("每次练习题量", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                androidx.compose.material3.Switch(checked = state.tutorHeuristic, onCheckedChange = viewModel::onTutorHeuristicChange)
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("优先提问而不是直接给答案", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                androidx.compose.material3.Switch(checked = state.tutorPreferQuestions, onCheckedChange = viewModel::onTutorPreferQuestionsChange)
                            }
                        }
                    }
                }
                // 贴心朋友：本地问候提示（只填入输入框，不自动发送、不调用模型）
                if (com.aichat.app.domain.role.CapabilityIds.COMPANION_GREETING in state.enabledCapabilities) {
                    item { Text("主动问候提示（本地）", style = MaterialTheme.typography.labelLarge) }
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "只作为聊天页快捷提示，点击后填入输入框由你修改再发送；不自动发消息，不调用模型。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                color = MaterialTheme.colorScheme.primary,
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
                    item {
                        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
        }
        if (!state.isNew) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = viewModel::exportConfig, modifier = Modifier.weight(1f)) {
                    Text("导出配置")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.clone(onCloned = { newId ->
                            onCloned(newId)
                        })
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("克隆好友") }
            }
        }
        Button(
            onClick = viewModel::save,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        ) { Text(stringResource(R.string.friend_save)) }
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
