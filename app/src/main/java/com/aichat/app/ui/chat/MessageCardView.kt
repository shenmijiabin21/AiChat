package com.aichat.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aichat.app.domain.card.CardCodec
import com.aichat.app.domain.card.CardStates
import com.aichat.app.domain.card.MessageCard
import com.aichat.app.domain.role.CardGate
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass

/**
 * 消息下方挂载的原生互动卡片（P3-02）：
 * - 样式沿用玻璃拟态，圆角、透明度、对比度与聊天一致；
 * - 卡片内容全部来自本地持久化的已校验 payload，不渲染模型给出的任意 HTML/脚本；
 * - 只有处于可操作状态（能力启用、消息活跃且完成、未处理）时才可点击提交；
 * - 关闭能力、旧版本消息或已处理的卡片仍可查看，但按钮禁用并显示原因。
 */
@Composable
fun MessageCardView(
    card: MessageCard,
    gate: CardGate,
    onSubmitQuiz: (cardId: String, selectedIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassStyle.current
    val canAct = gate is CardGate.Actionable
    when (card.type) {
        com.aichat.app.domain.card.CardProtocol.TYPE_QUIZ_CHOICE -> QuizChoiceCard(
            card = card,
            canAct = canAct,
            gateReason = (gate as? CardGate.ReadOnly)?.reason,
            onSubmit = { index -> onSubmitQuiz(card.cardId, index) },
            modifier = modifier,
        )
        else -> {
            // 未知或不支持的卡片类型：保留数据，但只作为普通占位显示，防止未来类型被误执行。
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(16.dp), elevation = 0.dp)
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
    }
}

@Composable
private fun QuizChoiceCard(
    card: MessageCard,
    canAct: Boolean,
    gateReason: String?,
    onSubmit: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassStyle.current
    val payload = remember(card.payloadJson) { CardCodec.decodeQuizPayload(card.payloadJson) }
    val result = remember(card.resultJson) { CardCodec.decodeQuizResult(card.resultJson) }
    if (payload == null) {
        Text(
            text = "题目内容损坏，已跳过显示",
            style = MaterialTheme.typography.labelSmall,
            color = glass.danger,
            modifier = modifier,
        )
        return
    }
    val answered = card.state == CardStates.ANSWERED && result != null
    Column(
        modifier = modifier
            .widthIn(max = 292.dp)
            .glass(RoundedCornerShape(16.dp), elevation = 2.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("随堂练习", style = MaterialTheme.typography.labelMedium, color = glass.accent, fontWeight = FontWeight.SemiBold)
            if (payload.topic.isNotBlank()) {
                Text("· ${payload.topic}", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
            }
        }
        Text(payload.question, style = MaterialTheme.typography.bodyMedium, color = glass.textPrimary)
        payload.options.forEachIndexed { index, option ->
            val selectedIndex = if (answered) result!!.selectedIndex else -1
            val isSelected = index == selectedIndex
            val isCorrect = answered && index == payload.correctIndex
            val isWrongSelected = isSelected && !isCorrect
            val rowBg = when {
                isCorrect -> glass.success.copy(alpha = 0.16f)
                isWrongSelected -> glass.danger.copy(alpha = 0.16f)
                isSelected -> glass.accent.copy(alpha = 0.14f)
                else -> glass.chip
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rowBg, RoundedCornerShape(10.dp))
                    .border(
                        1.dp,
                        when {
                            isCorrect -> glass.success
                            isWrongSelected -> glass.danger
                            else -> glass.divider
                        },
                        RoundedCornerShape(10.dp),
                    )
                    .clickable(enabled = canAct && !answered) { onSubmit(index) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = ('A' + index).toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        isCorrect -> glass.success
                        isWrongSelected -> glass.danger
                        else -> glass.textSecondary
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                Text(option, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary, modifier = Modifier.weight(1f))
                if (isCorrect) Text("✓ 正确", style = MaterialTheme.typography.labelSmall, color = glass.success)
                else if (isWrongSelected) Text("✗ 你的选择", style = MaterialTheme.typography.labelSmall, color = glass.danger)
            }
        }
        if (answered && result != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(10.dp), elevation = 0.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (result.correct) "回答正确" else "回答错误，正确答案：${('A' + result.correctIndex)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (result.correct) glass.success else glass.danger,
                )
                if (payload.explanation.isNotBlank()) {
                    Text(payload.explanation, style = MaterialTheme.typography.bodySmall, color = glass.textPrimary)
                }
                Text("本地判分，仅用于本次练习记录", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
            }
        } else if (gateReason != null) {
            Text(gateReason, style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        } else if (canAct) {
            Text("选择一个选项提交（本地判分）", style = MaterialTheme.typography.labelSmall, color = glass.textSecondary)
        }
    }
}
