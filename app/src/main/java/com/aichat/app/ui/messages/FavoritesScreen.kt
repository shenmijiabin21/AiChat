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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.data.local.Favorite
import com.aichat.app.ui.components.FriendAvatar
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 收藏消息列表：展示内容快照，点击复制，支持取消收藏。 */
@Composable
fun FavoritesScreen(
    onBack: () -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val favorites by viewModel.favorites.collectAsState()
    val style = LocalGlassStyle.current

    Column(Modifier.fillMaxSize()) {
        GlassNavBar(title = "收藏消息", onBack = onBack)
        if (favorites.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有收藏消息，在聊天中长按/点击气泡菜单即可收藏。", style = MaterialTheme.typography.bodyMedium, color = style.textSecondary, modifier = Modifier.padding(24.dp))
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(favorites, key = { it.id }) { favorite ->
                    FavoriteRow(favorite = favorite, onRemove = { viewModel.remove(favorite) })
                }
            }
        }
    }
}

@Composable
private fun FavoriteRow(favorite: Favorite, onRemove: () -> Unit) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val style = LocalGlassStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), elevation = 6.dp)
            .clickable { clipboard.setText(AnnotatedString(favorite.content)) }
            .padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FriendAvatar(avatar = if (favorite.senderType == "USER") "🙂" else "🤖", size = 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = favorite.senderName?.takeIf { it.isNotBlank() } ?: if (favorite.senderType == "USER") "我" else "AI 好友",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = style.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(favorite.createdAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
            Text(
                text = favorite.content,
                style = MaterialTheme.typography.bodyMedium,
                color = style.textPrimary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
            if (!favorite.note.isNullOrBlank()) {
                Text(
                    text = "备注：${favorite.note}",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "取消收藏", tint = style.textSecondary.copy(alpha = 0.7f))
        }
    }
}
