package com.aichat.app.ui.contacts

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aichat.app.domain.role.PersonalityTraits
import com.aichat.app.domain.role.RoleAiScope
import com.aichat.app.domain.role.RoleAiSuggestion
import com.aichat.app.domain.role.RoleDraftData
import com.aichat.app.domain.role.RoleProfileField
import com.aichat.app.domain.role.RoleProfilePrompt
import com.aichat.app.domain.role.RoleProfileConflict
import com.aichat.app.domain.role.RoleTemplateRegistry
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors

/** AI 辅助面板：选择范围、确认发送内容、逐项查看差异并采用/重试/放弃。 */
@Composable
fun RoleAiPanel(
    state: FriendEditUiState,
    onScopeChange: (RoleAiScope) -> Unit,
    onPrepare: () -> Unit,
    onCancelPreview: () -> Unit,
    onSend: () -> Unit,
    onCancelGeneration: () -> Unit,
    onAdoptField: (String) -> Unit,
    onAdoptAll: () -> Unit,
    onDiscard: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val ai = state.ai
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AI 辅助", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
        Text(
            "先查看所用模型与将发送的内容，确认后才会调用模型；模型建议不会自动写入正式资料，逐项采用或放弃均可。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RoleAiScope.all.forEach { scope ->
                FilterChip(
                    selected = ai.scope == scope,
                    onClick = { onScopeChange(scope) },
                    label = { Text(scope.label) },
                    enabled = !ai.isGenerating,
                )
            }
        }
        Text(ai.scope.description, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
        if (ai.modelLabel.isNotBlank()) {
            Text("最近一次请求模型：${ai.modelLabel}", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onPrepare, enabled = !ai.isGenerating) { Text("预览并生成") }
            if (ai.isGenerating) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("正在生成…", style = MaterialTheme.typography.labelMedium, color = style.textSecondary, modifier = Modifier.weight(1f))
                TextButton(onClick = onCancelGeneration) { Text("取消请求") }
            }
        }
        ai.error?.let { message ->
            Text(message, style = MaterialTheme.typography.bodySmall, color = style.danger)
        }
        ai.suggestion?.let { suggestion ->
            SuggestionList(
                suggestion = suggestion,
                currentDraft = state.draft,
                adopted = ai.adopted,
                onAdoptField = onAdoptField,
                onAdoptAll = onAdoptAll,
                onRetry = onPrepare,
                onDiscard = onDiscard,
            )
        }
    }
}

@Composable
private fun SuggestionList(
    suggestion: RoleAiSuggestion,
    currentDraft: RoleDraftData,
    adopted: Set<String>,
    onAdoptField: (String) -> Unit,
    onAdoptAll: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    val style = LocalGlassStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "建议（${suggestion.scope.label}）共 ${suggestion.fields.size} 项",
                style = MaterialTheme.typography.labelLarge,
                color = style.textPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAdoptAll) { Text("全部采用") }
            TextButton(onClick = onRetry, enabled = suggestion.fields.isNotEmpty()) { Text("重新生成") }
            TextButton(onClick = onDiscard) { Text("放弃") }
        }
        if (suggestion.staleFields.isNotEmpty()) {
            Text(
                "生成期间你已修改：${suggestion.staleFields.joinToString("、")}。这些字段采用时会保留你的最新内容，不会被旧建议覆盖。",
                style = MaterialTheme.typography.labelSmall,
                color = style.danger,
            )
        }
        suggestion.fields.forEach { field ->
            val adoptedField = field.key in adopted
            val currentText = currentDraft.read(field.key).trim()
            val stillAdoptable = currentText == suggestion.base.read(field.key).trim() || currentText.isEmpty()
            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(field.label, style = MaterialTheme.typography.labelLarge, color = style.accent, modifier = Modifier.weight(1f))
                    when {
                        adoptedField -> Text("已采用", style = MaterialTheme.typography.labelSmall, color = style.success)
                        !stillAdoptable -> Text("草稿已变动", style = MaterialTheme.typography.labelSmall, color = style.danger)
                        else -> TextButton(onClick = { onAdoptField(field.key) }) { Text("采用") }
                    }
                }
                val preview = field.preview()
                if (preview.isNotBlank()) {
                    Text(preview, style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                } else {
                    Text("完整内容：${field.proposed.take(200)}", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                }
            }
        }
    }
}

/** 发送前确认弹窗：展示所用模型、将发送的系统说明和用户内容，允许取消。 */
@Composable
fun RoleAiPreviewDialog(state: FriendEditUiState, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val preview = state.ai.pending ?: return
    val style = LocalGlassStyle.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认 AI 补全") },
        text = {
            Column(
                modifier = Modifier.height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("范围：${preview.scope.label}", style = MaterialTheme.typography.labelLarge, color = style.textPrimary)
                Text("模型：${preview.model}", style = MaterialTheme.typography.labelLarge, color = style.textPrimary)
                Text(
                    "本次会调用一次模型，仅发送下方内容；未确认前不会发出请求。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
                Text("将发送的系统说明（固定，不含额外隐私）", style = MaterialTheme.typography.labelMedium, color = style.accent)
                Text(
                    preview.systemText,
                    style = MaterialTheme.typography.bodySmall,
                    color = style.textSecondary,
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                )
                Text("将发送的角色草稿内容", style = MaterialTheme.typography.labelMedium, color = style.accent)
                Text(
                    preview.userText,
                    style = MaterialTheme.typography.bodySmall,
                    color = style.textSecondary,
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = state.ai.error == null) { Text("确认生成") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 模板应用预览弹窗：展示将应用的人设、开场白、建议能力与冲突字段。 */
@Composable
fun RoleTemplateDialog(
    prompt: TemplatePrompt,
    original: RoleDraftData,
    onApply: (preserveExisting: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val template = prompt.template
    val fields = RoleTemplateRegistry.fieldsOf(template)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("应用角色模板：${template.title}") },
        text = {
            Column(
                modifier = Modifier.height(460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(template.description, style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                Text("将应用的人设与开场白", style = MaterialTheme.typography.labelLarge, color = style.accent)
                fields.forEach { (key, value) ->
                    if (value.isBlank()) return@forEach
                    val label = original.fields().firstOrNull { it.key == key }?.label ?: key
                    DiffBlock(label = label, original = original.read(key), proposed = value)
                }
                if (prompt.conflicts.isNotEmpty()) {
                    Text(
                        "以下字段已有内容，将被模板覆盖：${prompt.conflicts.joinToString("、") { it.first }}。可选择「只补空白」保留它们。",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.danger,
                    )
                }
                if (prompt.suggestedCapabilities.isNotEmpty()) {
                    Text(
                        "建议开启的能力（仍需你自行在下方开关确认）：${prompt.suggestedCapabilities.joinToString("、")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                }
                Text(
                    "模板只在新建时应用，不会覆盖已有好友；应用后仍可任意修改。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
        },
        confirmButton = {
            Row {
                if (prompt.conflicts.isNotEmpty()) {
                    TextButton(onClick = { onApply(true) }) { Text("只补空白") }
                }
                TextButton(onClick = { onApply(false) }) { Text(if (prompt.conflicts.isEmpty()) "应用" else "覆盖并应用") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 资料预览：展示最终角色资料、性格冲突提示、开场白与能力。 */
@Composable
fun RolePreviewContent(
    state: FriendEditUiState,
    onExitPreview: () -> Unit,
    onStartTrial: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val profile = state.profile
    val friend = state.previewFriend
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FriendAvatar(avatar = state.avatar, size = 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(state.name.ifBlank { "未命名角色" }, style = MaterialTheme.typography.titleLarge, color = style.textPrimary)
                Text(
                    state.signature.ifBlank { "（未填写签名）" },
                    style = MaterialTheme.typography.labelMedium,
                    color = style.textSecondary,
                )
            }
        }
        if (state.conflicts.isNotEmpty()) {
            PreviewCard("需要确认的设定冲突") {
                state.conflicts.forEach { conflict ->
                    Text(conflict.message, style = MaterialTheme.typography.bodySmall, color = style.danger)
                }
                Text(
                    "提示不会阻止保存；聊天时会优先采用你写下的具体描述。可在「核心性格」中调整。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
        }
        PreviewCard("角色资料") {
            PreviewField("昵称", state.name)
            PreviewField("签名", state.signature)
            PreviewField("自称 / 对用户的称呼", listOfNotNull(
                state.callSelf.takeIf { it.isNotBlank() }?.let { "自称「$it」" },
                state.callUser.takeIf { it.isNotBlank() }?.let { "称呼用户「$it」" },
            ).joinToString("，"))
            PreviewField("交流风格", state.speakingStyle)
            PreviewField("回复长度", state.replyLength)
            PreviewField("角色背景", state.backgroundStory)
            val promptText = RoleProfilePrompt.compose(profile)
            if (promptText.isNotBlank()) {
                Text("扩展资料将拼入提示词：", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                Text(promptText, style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
            }
            if (promptText.isBlank() && state.backgroundStory.isBlank()) {
                Text("尚未填写扩展资料；仅使用上方基础字段与高级系统提示词。", style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
            }
        }
        PreviewCard("开场白") {
            Text(state.greeting.ifBlank { "（未填写开场白）" }, style = MaterialTheme.typography.bodyMedium, color = style.textPrimary)
        }
        PreviewCard("高级系统提示词") {
            Text(state.systemPrompt.ifBlank { "（未填写）" }, style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
        }
        PreviewCard("启用能力") {
            val names = state.enabledCapabilities.mapNotNull { com.aichat.app.domain.role.RoleCapabilityRegistry.spec(it)?.title }
            Text(
                if (names.isEmpty()) "（未启用额外能力）" else names.joinToString("、"),
                style = MaterialTheme.typography.bodyMedium,
                color = style.textPrimary,
            )
            Text(
                "模型：${state.model.ifBlank { "渠道默认" }}",
                style = MaterialTheme.typography.labelSmall,
                color = style.textSecondary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onExitPreview, modifier = Modifier.weight(1f)) { Text("返回修改") }
            OutlinedButton(onClick = onStartTrial, modifier = Modifier.weight(1f)) { Text("用当前资料试聊") }
        }
    }
}

/** 试聊面板：明确提示会产生模型调用且不写入正式记录。 */
@Composable
fun RoleTrialSection(
    state: FriendEditUiState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onExit: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val trial = state.trial
    var input by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("试聊（临时）", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                Text(
                    "使用当前草稿与所选模型，向「${state.name.ifBlank { "未命名角色" }}」发送一条消息。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
            TextButton(onClick = onExit) { Text("退出试聊") }
        }
        Text(
            "试聊会产生一次模型调用；内容不会写入正式聊天记录、长期记忆、关系进度或业务数据。",
            style = MaterialTheme.typography.labelSmall,
            color = style.danger,
        )
        if (trial.messages.isEmpty() && !trial.busy) {
            Text(
                "还没有消息。试试问一句，看看这个角色的语气是否符合预期。",
                style = MaterialTheme.typography.bodySmall,
                color = style.textSecondary,
            )
        }
        trial.messages.forEach { message ->
            val isUser = message.role == com.aichat.app.domain.model.ChatRole.USER
            Column(
                modifier = Modifier.fillMaxWidth().glass(
                    RoundedCornerShape(16.dp),
                    strong = isUser,
                    elevation = 0.dp,
                ).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            ) {
                Text(
                    if (isUser) "我" else state.name.ifBlank { "角色" },
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
                Text(message.text, style = MaterialTheme.typography.bodyMedium, color = style.textPrimary)
            }
        }
        if (trial.busy) {
            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(state.name.ifBlank { "角色" }, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                Text(
                    trial.streamingText.ifEmpty { "正在输入中…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textPrimary,
                )
            }
        }
        trial.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = style.danger) }
        if (trial.messages.isNotEmpty() || trial.busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("模型：${trial.model.ifBlank { state.model.ifBlank { "渠道默认" } }}", style = MaterialTheme.typography.labelSmall, color = style.textSecondary, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear, enabled = !trial.busy) { Text("清空试聊") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("输入试聊消息") },
                modifier = Modifier.weight(1f),
                enabled = !trial.busy,
                maxLines = 3,
                colors = glassTextFieldColors(),
            )
            if (trial.busy) {
                IconButton(onClick = onStop) {
                    Icon(Icons.Filled.Stop, contentDescription = "停止试聊", tint = style.danger)
                }
            } else {
                IconButton(
                    onClick = {
                        val text = input.trim()
                        if (text.isNotEmpty()) {
                            input = ""
                            onSend(text)
                        }
                    },
                    enabled = input.isNotBlank(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送试聊", tint = style.accent)
                }
            }
        }
    }
}
