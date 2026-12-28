package com.aichat.app.ui.study

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.StudyTopic
import com.aichat.app.domain.role.TopicStat
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.components.RoleTabs
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 学习记录面板（辅导老师）：
 * - 按主题展示本地练习次数与正确率（透明规则，不生成能力等级/考试分数）；
 * - 薄弱点由「错题较多或正确率偏低」的简单规则标出；
 * - 简答题可手动修正判定；主题与答题记录可单独删除或清空。
 */
@Composable
fun StudyPanelScreen(
    onBack: () -> Unit,
    onContinuePractice: (String) -> Unit = {},
    viewModel: StudyPanelViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val data by viewModel.data.collectAsState()
    val style = LocalGlassStyle.current
    var tab by remember { mutableStateOf(0) }
    var pendingClearAll by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        GlassNavBar(
            title = "${state.friendName.ifBlank { "老师" }} · 学习记录",
            onBack = onBack,
            actions = {
                if (data.attempts.isNotEmpty() || data.topics.isNotEmpty()) {
                    TextButton(onClick = { pendingClearAll = true }) { Text("清空") }
                }
            },
        )
        RoleTabs(
            sections = listOf("进度与薄弱点" to data.topics.size, "练习记录" to data.attempts.size),
            selected = tab,
            onSelect = { tab = it },
        )
        state.message?.let { text ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.bodySmall, color = style.textPrimary, modifier = Modifier.weight(1f))
                TextButton(onClick = viewModel::consumeMessage) { Text("知道了") }
            }
        }
        if (!viewModel.canUseProgress && !viewModel.canUseQuiz) {
            Text(
                "当前好友未启用「随堂练习」或「学习进度」能力；已保存的学习记录仍可查看和删除。",
                style = MaterialTheme.typography.bodySmall,
                color = style.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    .glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
        if (tab == 0) ProgressTab(
            data = data,
            onDeleteTopic = viewModel::deleteTopic,
            onContinuePractice = onContinuePractice,
        ) else AttemptsTab(
            attempts = data.attempts,
            canUseQuiz = viewModel.canUseQuiz,
            onCorrect = viewModel::correctAttempt,
            onDelete = viewModel::deleteAttempt,
        )
    }

    if (pendingClearAll) {
        AlertDialog(
            onDismissRequest = { pendingClearAll = false },
            title = { Text("清空学习记录") },
            text = { Text("删除该好友的全部学习主题与练习记录，无法恢复。") },
            confirmButton = { TextButton(onClick = { pendingClearAll = false; viewModel.clearAll() }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { pendingClearAll = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun ProgressTab(
    data: StudyPanelData,
    onDeleteTopic: (StudyTopic) -> Unit,
    onContinuePractice: (String) -> Unit = {},
) {
    val style = LocalGlassStyle.current
    val overview = data.overview
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = 6.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("总体", style = MaterialTheme.typography.labelLarge, color = style.textPrimary)
                Text(
                    "共作答 ${overview.totalAttempts} 次，已判定 ${overview.judgedAttempts} 次" +
                        (overview.accuracy?.let { "，正确率 ${(it * 100).toInt()}%" } ?: "（暂无已判定题目）"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textPrimary,
                )
                Text(
                    "统计仅基于本地记录的答题结果，不代表能力等级或考试成绩。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
        }
        if (overview.weakTopics.isNotEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("薄弱点建议复习", style = MaterialTheme.typography.labelLarge, color = style.danger)
                    Text(
                        overview.weakTopics.joinToString("、"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = style.textPrimary,
                    )
                }
            }
        }
        if (data.topics.isEmpty()) {
            item {
                Text(
                    "还没有学习记录。在聊天中让老师出题并提交答案后，会自动按主题统计。",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.textSecondary,
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        } else {
            items(data.topics, key = { it.id }) { topic ->
                val stat: TopicStat? = overview.topics.firstOrNull { it.topicTitle == topic.title }
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(topic.title, style = MaterialTheme.typography.titleMedium, color = style.textPrimary, fontWeight = FontWeight.SemiBold)
                        val detail = when {
                            stat == null -> "暂无练习记录"
                            stat.judged == 0 -> "作答 ${stat.attempts} 次（尚未判定）"
                            else -> "作答 ${stat.attempts} 次 · 正确 ${stat.correct}/${stat.judged} · 正确率 ${((stat.accuracy ?: 0f) * 100).toInt()}%"
                        }
                        Text(detail, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
                        if (stat?.needsReview == true) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("建议复习", style = MaterialTheme.typography.labelSmall, color = style.danger)
                                Text(
                                    "继续练习",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.accent,
                                    modifier = Modifier.clickable { onContinuePractice(topic.title) }.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    IconButton(onClick = { onDeleteTopic(topic) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除主题", tint = style.danger)
                    }
                }
            }
        }
    }
}

@Composable
private fun AttemptsTab(
    attempts: List<StudyAttempt>,
    canUseQuiz: Boolean,
    onCorrect: (StudyAttempt, Boolean) -> Unit,
    onDelete: (StudyAttempt) -> Unit,
) {
    val style = LocalGlassStyle.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = 6.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (attempts.isEmpty()) {
            item {
                Text(
                    "还没有练习记录。在聊天中提交题目卡片的答案后会自动记录；错误答案会原样保留。",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.textSecondary,
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        } else {
            items(attempts, key = { it.id }) { attempt ->
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val verdict = when (attempt.correct) {
                            true -> "正确"
                            false -> "错误"
                            null -> "待判定"
                        }
                        val verdictColor = when (attempt.correct) {
                            true -> style.success
                            false -> style.danger
                            null -> style.textSecondary
                        }
                        Text(
                            "${attempt.topicTitle.ifBlank { "未分类" }} · ${typeLabel(attempt.questionType)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = style.accent,
                            modifier = Modifier.weight(1f),
                        )
                        Text(verdict, style = MaterialTheme.typography.labelMedium, color = verdictColor, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { onDelete(attempt) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除记录", tint = style.danger)
                        }
                    }
                    Text(attempt.question, style = MaterialTheme.typography.bodyMedium, color = style.textPrimary)
                    Text("你的作答：${attempt.userAnswer.ifBlank { "（空）" }}", style = MaterialTheme.typography.bodySmall, color = style.textPrimary)
                    if (attempt.correct == false || attempt.evaluationSource != "LOCAL") {
                        if (attempt.correctAnswer.isNotBlank()) {
                            Text("参考答案：${attempt.correctAnswer}", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                        }
                    }
                    if (attempt.explanation.isNotBlank()) {
                        Text("解析：${attempt.explanation}", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                    }
                    val source = when (attempt.evaluationSource) {
                        "AI" -> "AI 评估（可能有误，可手动修正）"
                        "MANUAL" -> "已手动修正"
                        "LOCAL" -> "本地判分"
                        else -> attempt.evaluationSource
                    }
                    Text(
                        "$source · ${formatTime(attempt.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                    if (canUseQuiz && attempt.questionType == "SHORT") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "手动判为正确",
                                style = MaterialTheme.typography.labelSmall,
                                color = style.success,
                                modifier = Modifier.glass(RoundedCornerShape(12.dp), elevation = 0.dp)
                                    .clickable { onCorrect(attempt, true) }.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Text(
                                "手动判为错误",
                                style = MaterialTheme.typography.labelSmall,
                                color = style.danger,
                                modifier = Modifier.glass(RoundedCornerShape(12.dp), elevation = 0.dp)
                                    .clickable { onCorrect(attempt, false) }.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun typeLabel(type: String): String = when (type) {
    "SINGLE" -> "单选"
    "MULTI" -> "多选"
    "SHORT" -> "简答"
    else -> type
}

private fun formatTime(epochMs: Long): String =
    runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs)) }.getOrDefault("")
