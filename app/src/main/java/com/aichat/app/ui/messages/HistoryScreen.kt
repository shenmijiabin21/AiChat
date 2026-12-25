package com.aichat.app.ui.messages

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.data.repository.SearchHit
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 聊天记录全文搜索：消息级 LIKE 查询 + 分页，支持按会话与日期筛选，点击结果跳到具体消息。 */
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onThreadClick: (String) -> Unit,
    onMessageClick: (threadId: String, messageId: String) -> Unit = { threadId, _ -> onThreadClick(threadId) },
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val style = LocalGlassStyle.current
    var showDateMenu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        GlassNavBar(
            title = "聊天记录",
            onBack = onBack,
            actions = {
                TextButton(onClick = { showDateMenu = !showDateMenu }) {
                    Text(if (state.fromTime != null) "日期 ✓" else "日期", color = style.accent)
                }
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(46.dp)
                .glass(RoundedCornerShape(23.dp), elevation = 4.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = style.textPrimary),
                cursorBrush = SolidColor(style.accent),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) {
                            Text("搜索消息内容（支持按好友/日期筛选）", style = MaterialTheme.typography.bodyMedium, color = style.textSecondary)
                        }
                        inner()
                    }
                },
            )
            if (state.query.isNotEmpty()) {
                Text(
                    text = "清除",
                    fontSize = 12.sp,
                    color = style.accent,
                    modifier = Modifier
                        .clickable { viewModel.onQueryChange("") }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        if (showDateMenu) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    "不限" to null,
                    "今天" to "today",
                    "近7天" to "7d",
                    "近30天" to "30d",
                ).forEach { (label, key) ->
                    val selected = (key == null && state.fromTime == null) || (key != null && isRangeSelected(state.fromTime, key))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) style.accent else style.textSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .glass(RoundedCornerShape(14.dp), elevation = 0.dp)
                            .clickable {
                                val (from, to) = rangeFor(key)
                                viewModel.setDateRange(from, to)
                                showDateMenu = false
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                if (state.threadIdFilter != null) {
                    Text(
                        text = "清除筛选",
                        style = MaterialTheme.typography.labelMedium,
                        color = style.accent,
                        modifier = Modifier.clickable { viewModel.clearFilters() }.padding(horizontal = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            state.query.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("输入关键词搜索历史消息", style = MaterialTheme.typography.bodyMedium, color = style.textSecondary)
            }
            state.hits.isEmpty() && !state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    state.message ?: "没有找到匹配的消息",
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textSecondary,
                )
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "summary") {
                    Text(
                        text = "找到 ${state.total} 条相关消息${if (state.hasMore) "（可继续加载）" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                items(state.hits, key = { it.messageId }) { hit ->
                    SearchHitRow(hit = hit, onClick = { onMessageClick(hit.threadId, hit.messageId) })
                }
                if (state.hasMore) {
                    item(key = "more") {
                        TextButton(
                            onClick = viewModel::loadMore,
                            enabled = !state.loading,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (state.loading) "加载中…" else "加载更多") }
                    }
                }
            }
        }
    }
}

private fun isRangeSelected(fromTime: Long?, key: String): Boolean {
    if (fromTime == null) return false
    val expected = rangeFor(key).first ?: return false
    return kotlin.math.abs(fromTime - expected) < 86_400_000L
}

private fun rangeFor(key: String?): Pair<Long?, Long?> {
    if (key == null) return null to null
    val calendar = Calendar.getInstance()
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    val todayStart = calendar.timeInMillis
    val now = System.currentTimeMillis()
    return when (key) {
        "today" -> todayStart to now
        "7d" -> todayStart - 6 * 86_400_000L to now
        "30d" -> todayStart - 29 * 86_400_000L to now
        else -> null to null
    }
}

@Composable
private fun SearchHitRow(hit: SearchHit, onClick: () -> Unit) {
    val style = LocalGlassStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), elevation = 6.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FriendAvatar(avatar = if (hit.senderType == "USER") "🙂" else "🤖", size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = hit.threadTitle?.takeIf { it.isNotBlank() } ?: "聊天",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = style.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatDateTime(hit.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
            Text(
                text = hit.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = style.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun formatDateTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(timestamp))
}
