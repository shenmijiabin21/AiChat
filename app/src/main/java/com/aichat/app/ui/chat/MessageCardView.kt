package com.aichat.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.domain.card.CardCodec
import com.aichat.app.domain.card.CardProtocol
import com.aichat.app.domain.card.CardStates
import com.aichat.app.domain.card.MessageCard
import com.aichat.app.domain.role.CardGate
import com.aichat.app.domain.role.ReminderTime
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors
import com.aichat.app.ui.theme.blueGlass
import com.aichat.app.ui.theme.touchGlint

/** 卡片动作回调集合：统一传给各类卡片渲染。 */
data class MessageCardActions(
    val onSubmitQuiz: (cardId: String, selectedIndex: Int) -> Unit = { _, _ -> },
    val onSubmitQuizMulti: (cardId: String, selectedIndices: Collection<Int>) -> Unit = { _, _ -> },
    val onSubmitShort: (cardId: String, answer: String) -> Unit = { _, _ -> },
    val onCorrectShort: (cardId: String, correct: Boolean) -> Unit = { _, _ -> },
    val onEvaluateShortAi: (cardId: String) -> Unit = {},
    val onConfirmMood: (cardId: String, mood: String, note: String?) -> Unit = { _, _, _ -> },
    val onConfirmEvent: (cardId: String, title: String, detail: String, shareable: Boolean) -> Unit = { _, _, _, _ -> },
    val onConfirmTodo: (cardId: String, title: String, notes: String, dueAt: Long?, priority: Int) -> Unit = { _, _, _, _, _ -> },
    val onConfirmReminder: (cardId: String, title: String, remindAt: Long?, note: String) -> Unit = { _, _, _, _ -> },
    val onDismissProposal: (cardId: String) -> Unit = {},
)

/**
 * 消息下方挂载的原生互动卡片：
 * - 样式沿用玻璃拟态，圆角、透明度、对比度与聊天一致；
 * - 卡片内容全部来自本地持久化的已校验 payload，不渲染模型给出的任意 HTML/脚本；
 * - 只有处于可操作状态（能力启用、消息活跃且完成、未处理）时才可点击/确认；
 * - 关闭能力、旧版本消息或已处理的卡片仍可查看，但按钮禁用并显示原因。
 */
@Composable
fun MessageCardView(
    card: MessageCard,
    gate: CardGate,
    actions: MessageCardActions,
    modifier: Modifier = Modifier,
) {
    val canAct = gate is CardGate.Actionable
    val gateReason = (gate as? CardGate.ReadOnly)?.reason
    when (card.type) {
        CardProtocol.TYPE_QUIZ_CHOICE -> QuizChoiceCard(card, canAct, gateReason, { actions.onSubmitQuiz(card.cardId, it) }, modifier)
        CardProtocol.TYPE_QUIZ_MULTI_CHOICE -> QuizMultiCard(card, canAct, gateReason, { actions.onSubmitQuizMulti(card.cardId, it) }, modifier)
        CardProtocol.TYPE_QUIZ_SHORT_ANSWER -> QuizShortCard(card, canAct, gateReason, actions, modifier)
        CardProtocol.TYPE_MOOD_CHECKIN -> MoodCheckinCard(card, canAct, gateReason, { mood, note -> actions.onConfirmMood(card.cardId, mood, note) }, modifier)
        CardProtocol.TYPE_EVENT_NOTE -> EventNoteCard(card, canAct, gateReason, { t, d, s -> actions.onConfirmEvent(card.cardId, t, d, s) }, { actions.onDismissProposal(card.cardId) }, modifier)
        CardProtocol.TYPE_TODO_PROPOSAL -> TodoProposalCard(card, canAct, gateReason, { t, n, d, p -> actions.onConfirmTodo(card.cardId, t, n, d, p) }, { actions.onDismissProposal(card.cardId) }, modifier)
        CardProtocol.TYPE_REMINDER_PROPOSAL -> ReminderProposalCard(card, canAct, gateReason, { t, at, n -> actions.onConfirmReminder(card.cardId, t, at, n) }, { actions.onDismissProposal(card.cardId) }, modifier)
        else -> UnknownCard(card, modifier)
    }
}

@Composable
private fun UnknownCard(card: MessageCard, modifier: Modifier) {
    val glass = LocalGlassStyle.current
    Column(
        modifier = modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text("互动卡片", style = MaterialTheme.typography.labelMedium, color = glass.textSecondary)
        Text(
            "当前版本不支持该卡片类型（${card.type}），仅保留内容。",
            style = MaterialTheme.typography.labelSmall,
            color = glass.textSecondary,
        )
    }
}

@Composable
private fun CardShell(
    title: String,
    topic: String = "",
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassStyle.current
    Column(
        modifier = modifier.widthIn(max = 304.dp).fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), strong = true, elevation = 5.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = glass.textPrimary, fontWeight = FontWeight.SemiBold)
            if (topic.isNotBlank()) {
                Text("· $topic", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
            }
        }
        content()
    }
}

private fun cardRowColors(selected: Boolean, correct: Boolean, wrong: Boolean, glass: com.aichat.app.ui.theme.GlassStyle): androidx.compose.ui.graphics.Color = when {
    correct -> glass.success.copy(alpha = 0.16f)
    wrong -> glass.danger.copy(alpha = 0.16f)
    selected -> glass.accent.copy(alpha = 0.14f)
    else -> glass.chip
}

@Composable
private fun OptionRow(
    label: String,
    text: String,
    selected: Boolean,
    correct: Boolean,
    wrong: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val glass = LocalGlassStyle.current
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(cardRowColors(selected, correct, wrong, glass), RoundedCornerShape(10.dp))
            .border(1.dp, when { correct -> glass.success; wrong -> glass.danger; selected -> glass.accent; else -> glass.divider }, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = when { correct -> glass.success; wrong -> glass.danger; else -> glass.textSecondary },
            fontWeight = FontWeight.SemiBold,
        )
        Text(text, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary, modifier = Modifier.weight(1f))
        if (correct) Text("✓ 正确", style = MaterialTheme.typography.labelSmall, color = glass.success)
        else if (wrong) Text("✗ 你的选择", style = MaterialTheme.typography.labelSmall, color = glass.danger)
    }
}

@Composable
private fun QuizChoiceCard(card: MessageCard, canAct: Boolean, gateReason: String?, onSubmit: (Int) -> Unit, modifier: Modifier) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeQuizPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeQuizResult(card.resultJson) }
    if (payload == null) {
        Text("题目内容损坏，已跳过显示", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    val answered = card.state == CardStates.ANSWERED && result != null
    CardShell(title = "随堂练习 · 单选", topic = payload.topic, modifier = modifier) {
        Text(payload.question, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
        payload.options.forEachIndexed { index, option ->
            val isSelected = answered && result!!.selectedIndex == index
            val isCorrect = answered && index == payload.correctIndex
            OptionRow(
                label = ('A' + index).toString(), text = option,
                selected = false, correct = isCorrect, wrong = isSelected && !isCorrect,
                enabled = canAct && !answered, onClick = { onSubmit(index) },
            )
        }
        if (answered && result != null) {
            ResultBlock(
                verdict = if (result.correct) "回答正确" else "回答错误，正确答案：${('A' + result.correctIndex)}",
                verdictOk = result.correct,
                explanation = payload.explanation,
                sourceLabel = "本地判分，已记录本次练习",
            )
        } else {
            FooterHint(gateReason, canAct, "选择一个选项提交（本地判分）")
        }
    }
}

@Composable
private fun QuizMultiCard(card: MessageCard, canAct: Boolean, gateReason: String?, onSubmit: (Collection<Int>) -> Unit, modifier: Modifier) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeQuizMultiPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeQuizMultiResult(card.resultJson) }
    if (payload == null) {
        Text("题目内容损坏，已跳过显示", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    val answered = card.state == CardStates.ANSWERED && result != null
    var selected by remember(card.cardId) { mutableStateOf(setOf<Int>()) }
    CardShell(title = "随堂练习 · 多选", topic = payload.topic, modifier = modifier) {
        Text(payload.question, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
        payload.options.forEachIndexed { index, option ->
            val isSelected = if (answered) index in result!!.selectedIndices else index in selected
            val isCorrect = answered && index in payload.correctIndices
            val isPicked = answered && index in result!!.selectedIndices
            OptionRow(
                label = ('A' + index).toString(), text = option,
                selected = isSelected, correct = isCorrect, wrong = isPicked && !isCorrect,
                enabled = canAct && !answered,
                onClick = {
                    selected = if (index in selected) selected - index else selected + index
                },
            )
        }
        if (answered && result != null) {
            val correctText = result.correctIndices.joinToString("、") { ('A' + it).toString() }
            ResultBlock(
                verdict = if (result.correct) "回答正确" else "回答错误，正确答案：$correctText",
                verdictOk = result.correct,
                explanation = payload.explanation,
                sourceLabel = "本地判分（完全匹配才算对），已记录本次练习",
            )
        } else if (canAct) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "提交所选（${selected.size}）",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected.isEmpty()) glass.textSecondary else glass.accent,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                        .clickable(enabled = selected.isNotEmpty()) { onSubmit(selected) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text("可多选", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
            }
        } else {
            FooterHint(gateReason, false, "")
        }
    }
}

@Composable
private fun QuizShortCard(card: MessageCard, canAct: Boolean, gateReason: String?, actions: MessageCardActions, modifier: Modifier) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeQuizShortPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeQuizShortResult(card.resultJson) }
    if (payload == null) {
        Text("题目内容损坏，已跳过显示", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    var answer by remember(card.cardId) { mutableStateOf("") }
    CardShell(title = "随堂练习 · 简答", topic = payload.topic, modifier = modifier) {
        Text(payload.question, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
        if (result == null) {
            OutlinedTextField(
                value = answer,
                onValueChange = { answer = it.take(1000) },
                placeholder = { Text("写下你的答案…") },
                modifier = Modifier.fillMaxWidth(),
                colors = glassTextFieldColors(),
                maxLines = 4,
                enabled = canAct,
            )
            Text(
                "提交作答",
                style = MaterialTheme.typography.labelMedium,
                color = if (canAct && answer.isNotBlank()) glass.accent else glass.textSecondary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                    .clickable(enabled = canAct && answer.isNotBlank()) { actions.onSubmitShort(card.cardId, answer) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
            FooterHint(gateReason, canAct, "简答题不自动判分，提交后由你判断或手动修正")
        } else {
            Text("你的作答：${result.answer}", style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
            val verdict = when (result.evaluatedCorrect) {
                true -> "已判定：正确"
                false -> "已判定：错误"
                null -> "尚未判定"
            }
            val sourceLabel = when (result.evaluationSource) {
                "AI" -> "AI 评估（可能有误，可手动修正）"
                "MANUAL" -> "已手动修正"
                else -> "简答题不自动判分，请自行对照参考答案"
            }
            ResultBlock(verdict = verdict, verdictOk = result.evaluatedCorrect == true, explanation = payload.explanation, sourceLabel = sourceLabel)
            if (payload.referenceAnswer.isNotBlank()) {
                Text("参考答案：${payload.referenceAnswer}", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
            }
            if (canAct) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "判为正确", style = MaterialTheme.typography.labelSmall, color = glass.success, fontWeight = FontWeight.Medium,
                        modifier = Modifier.glass(RoundedCornerShape(12.dp), elevation = 0.dp)
                            .clickable { actions.onCorrectShort(card.cardId, true) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Text(
                        "判为错误", style = MaterialTheme.typography.labelSmall, color = glass.danger, fontWeight = FontWeight.Medium,
                        modifier = Modifier.glass(RoundedCornerShape(12.dp), elevation = 0.dp)
                            .clickable { actions.onCorrectShort(card.cardId, false) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Text(
                        "AI 评估", style = MaterialTheme.typography.labelSmall, color = glass.accent, fontWeight = FontWeight.Medium,
                        modifier = Modifier.glass(RoundedCornerShape(12.dp), elevation = 0.dp)
                            .clickable { actions.onEvaluateShortAi(card.cardId) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            } else {
                FooterHint(gateReason, false, "")
            }
        }
    }
}

private fun moodIcon(label: String): String? = when (label) {
    "开心", "快乐", "高兴" -> "😊"
    "平静", "放松" -> "😌"
    "疲惫", "有点累", "累" -> "😔"
    "难过", "伤心" -> "😢"
    "生气" -> "😠"
    "焦虑", "紧张" -> "😟"
    else -> null
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MoodCheckinCard(card: MessageCard, canAct: Boolean, gateReason: String?, onConfirm: (String, String?) -> Unit, modifier: Modifier) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeMoodPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeMoodResult(card.resultJson) }
    if (payload == null) {
        Text("心情卡片内容损坏", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    var selected by remember(card.cardId) { mutableStateOf<String?>(null) }
    var note by remember(card.cardId) { mutableStateOf("") }
    CardShell(title = "此刻的心情", modifier = modifier) {
        Text(payload.prompt, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
        if (card.state == CardStates.ACCEPTED && result != null) {
            Text("已记录：${result.mood}", style = MaterialTheme.typography.bodyMedium, color = glass.success, fontWeight = FontWeight.SemiBold)
            result.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary) }
            Text("${ReminderTime.display(result.recordedAt)} · 已保存为本地心情日记", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        } else {
            // 选项数量和文案由卡片决定，只装饰已认识的心情，不改动提交值。
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = 4,
            ) {
                payload.options.forEach { option ->
                    val chosen = selected == option
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        modifier = Modifier.widthIn(min = 56.dp)
                            .clip(shape)
                            .background(if (chosen) glass.accent.copy(alpha = .16f) else glass.chip)
                            .border(if (chosen) 1.5.dp else 1.dp, if (chosen) glass.accent else glass.divider, shape)
                            .clickable(enabled = canAct) { selected = option }
                            .padding(horizontal = 7.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        moodIcon(option)?.let { Text(it, fontSize = 24.sp, lineHeight = 30.sp) }
                        Text(
                            option, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                            color = if (chosen) glass.accent else glass.textPrimary,
                        )
                    }
                }
            }
            if (payload.allowNote) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    placeholder = { Text("备注（可选）") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassTextFieldColors(),
                    maxLines = 2,
                    enabled = canAct,
                )
            }
            val ready = canAct && selected != null
            val buttonShape = RoundedCornerShape(22.dp)
            Text(
                "确认记录", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                color = if (ready) Color.White else glass.textSecondary, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth()
                    .then(
                        if (ready) Modifier.blueGlass(buttonShape).touchGlint()
                        else Modifier.clip(buttonShape).background(glass.chip),
                    )
                    .clickable(enabled = ready) {
                        selected?.let { onConfirm(it, note.trim().ifEmpty { null }) }
                    }
                    .padding(vertical = 12.dp),
            )
            Text("只记录你选择的内容，保存在本机", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
            if (!canAct) FooterHint(gateReason, false, "")
        }
    }
}

@Composable
private fun EventNoteCard(
    card: MessageCard, canAct: Boolean, gateReason: String?,
    onConfirm: (String, String, Boolean) -> Unit, onDismiss: () -> Unit, modifier: Modifier,
) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeEventPayload(card.payloadJson) }
    if (payload == null) {
        Text("事件卡片内容损坏", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    var title by remember(card.cardId) { mutableStateOf(payload.title) }
    var detail by remember(card.cardId) { mutableStateOf(payload.detail) }
    var shareable by remember(card.cardId) { mutableStateOf(payload.shareable) }
    val accepted = card.state == CardStates.ACCEPTED
    val dismissed = card.state == CardStates.DISMISSED
    CardShell(title = "重要回忆", modifier = modifier) {
        if (accepted || dismissed) {
            Text(if (accepted) "已保存到本地重要回忆" else "已忽略，不保存", style = MaterialTheme.typography.bodySmall, color = if (accepted) glass.success else glass.textSecondary)
            if (accepted) Text(title, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary, fontWeight = FontWeight.SemiBold)
        } else {
            OutlinedTextField(title, { title = it.take(60) }, label = { Text("事件标题") }, modifier = Modifier.fillMaxWidth(), colors = glassTextFieldColors(), enabled = canAct, singleLine = true)
            OutlinedTextField(detail, { detail = it.take(1000) }, label = { Text("补充说明") }, modifier = Modifier.fillMaxWidth(), colors = glassTextFieldColors(), enabled = canAct, maxLines = 3)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("允许进入上下文", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = shareable, onCheckedChange = { shareable = it }, enabled = canAct)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "确认保存", style = MaterialTheme.typography.labelMedium, color = if (canAct && title.isNotBlank()) glass.accent else glass.textSecondary, fontWeight = FontWeight.Medium,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                        .clickable(enabled = canAct && title.isNotBlank()) { onConfirm(title, detail, shareable) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "忽略", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary,
                    modifier = Modifier.clickable(enabled = canAct) { onDismiss() }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            if (!canAct) FooterHint(gateReason, false, "")
        }
    }
}

@Composable
private fun TodoProposalCard(
    card: MessageCard, canAct: Boolean, gateReason: String?,
    onConfirm: (String, String, Long?, Int) -> Unit, onDismiss: () -> Unit, modifier: Modifier,
) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeTodoProposalPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeTodoProposalResult(card.resultJson) }
    if (payload == null) {
        Text("待办卡片内容损坏", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    var title by remember(card.cardId) { mutableStateOf(payload.title) }
    var notes by remember(card.cardId) { mutableStateOf(payload.notes) }
    var priority by remember(card.cardId) { mutableStateOf(payload.priority) }
    val accepted = card.state == CardStates.ACCEPTED
    val dismissed = card.state == CardStates.DISMISSED
    CardShell(title = "待办建议", modifier = modifier) {
        if (accepted || dismissed) {
            Text(
                if (accepted) "已创建本地待办" else "已忽略，不创建待办",
                style = MaterialTheme.typography.bodySmall,
                color = if (accepted && result?.accepted == true) glass.success else glass.textSecondary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(title, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
            if (accepted) Text("可在「生活计划 → 待办」中查看和勾选", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        } else {
            OutlinedTextField(title, { title = it.take(80) }, label = { Text("待办标题") }, modifier = Modifier.fillMaxWidth(), colors = glassTextFieldColors(), enabled = canAct, singleLine = true)
            OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text("补充说明") }, modifier = Modifier.fillMaxWidth(), colors = glassTextFieldColors(), enabled = canAct, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("优先级", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
                (1..3).forEach { level ->
                    val chosen = priority == level
                    Text(
                        when (level) { 1 -> "高"; 2 -> "中"; else -> "低" },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chosen) glass.onAccent else glass.textPrimary,
                        modifier = Modifier.background(if (chosen) glass.accent else glass.chip, RoundedCornerShape(10.dp))
                            .clickable(enabled = canAct) { priority = level }.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            payload.suggestedDueAt?.let {
                Text("建议到期：${ReminderTime.display(it)}（创建后可在面板编辑）", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "确认创建", style = MaterialTheme.typography.labelMedium, color = if (canAct && title.isNotBlank()) glass.accent else glass.textSecondary, fontWeight = FontWeight.Medium,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                        .clickable(enabled = canAct && title.isNotBlank()) { onConfirm(title, notes, payload.suggestedDueAt, priority) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "忽略", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary,
                    modifier = Modifier.clickable(enabled = canAct) { onDismiss() }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            FooterHint(gateReason, canAct, "只有点击确认后才会写入本地待办")
        }
    }
}

@Composable
private fun ReminderProposalCard(
    card: MessageCard, canAct: Boolean, gateReason: String?,
    onConfirm: (String, Long?, String) -> Unit, onDismiss: () -> Unit, modifier: Modifier,
) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeReminderProposalPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeReminderProposalResult(card.resultJson) }
    if (payload == null) {
        Text("提醒卡片内容损坏", style = MaterialTheme.typography.labelSmall, color = glass.danger, modifier = modifier)
        return
    }
    var title by remember(card.cardId) { mutableStateOf(payload.title) }
    var note by remember(card.cardId) { mutableStateOf(payload.note) }
    var timeInput by remember(card.cardId) {
        mutableStateOf(payload.suggestedAt?.takeIf { payload.timeConfirmed }?.let { ReminderTime.display(it) } ?: "")
    }
    var timeError by remember(card.cardId) { mutableStateOf<String?>(null) }
    val accepted = card.state == CardStates.ACCEPTED
    val dismissed = card.state == CardStates.DISMISSED
    CardShell(title = "提醒建议", modifier = modifier) {
        if (accepted || dismissed) {
            Text(
                if (accepted) "已创建本地提醒（非精确调度）" else "已忽略，不创建提醒",
                style = MaterialTheme.typography.bodySmall,
                color = if (accepted && result?.accepted == true) glass.success else glass.textSecondary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(title, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
            if (accepted) Text("可在「生活计划 → 提醒」中查看、完成或取消", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        } else {
            OutlinedTextField(title, { title = it.take(80) }, label = { Text("提醒内容") }, modifier = Modifier.fillMaxWidth(), colors = glassTextFieldColors(), enabled = canAct, singleLine = true)
            OutlinedTextField(
                value = timeInput,
                onValueChange = { timeInput = it; timeError = null },
                label = { Text("提醒时间（本地时区，如 2026-12-31 09:00）") },
                modifier = Modifier.fillMaxWidth(),
                colors = glassTextFieldColors(),
                enabled = canAct,
                singleLine = true,
                supportingText = {
                    Text(
                        timeError ?: if (payload.suggestedAt != null && payload.timeConfirmed) "模型建议时间，请确认后再创建" else "请填写明确时间（模型不会替你猜时间）",
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
            )
            OutlinedTextField(note, { note = it.take(500) }, label = { Text("备注（可选）") }, modifier = Modifier.fillMaxWidth(), colors = glassTextFieldColors(), enabled = canAct, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "确认创建", style = MaterialTheme.typography.labelMedium, color = if (canAct && title.isNotBlank() && timeInput.isNotBlank()) glass.accent else glass.textSecondary, fontWeight = FontWeight.Medium,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                        .clickable(enabled = canAct && title.isNotBlank() && timeInput.isNotBlank()) {
                            val now = System.currentTimeMillis()
                            when (val parsed = ReminderTime.parseUserTime(timeInput, now)) {
                                is com.aichat.app.domain.role.ParsedTime.Ok -> { timeError = null; onConfirm(title, parsed.at, note) }
                                is com.aichat.app.domain.role.ParsedTime.Error -> timeError = parsed.message
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "忽略", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary,
                    modifier = Modifier.clickable(enabled = canAct) { onDismiss() }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            if (!canAct) FooterHint(gateReason, false, "")
        }
    }
}

@Composable
private fun ResultBlock(verdict: String, verdictOk: Boolean, explanation: String, sourceLabel: String) {
    val glass = LocalGlassStyle.current
    Column(
        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(10.dp), elevation = 0.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(verdict, style = MaterialTheme.typography.labelMedium, color = if (verdictOk) glass.success else glass.danger)
        if (explanation.isNotBlank()) Text(explanation, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
        Text(sourceLabel, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
    }
}

@Composable
private fun FooterHint(gateReason: String?, canAct: Boolean, hint: String) {
    val glass = LocalGlassStyle.current
    when {
        gateReason != null -> Text(gateReason, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        canAct && hint.isNotBlank() -> Text(hint, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
    }
}
