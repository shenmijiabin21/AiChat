package com.aichat.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.aichat.app.data.avatar.AvatarRefs
import java.io.File

/**
 * 统一头像：Friend.avatar 指向已保存的图片文件时用 Coil 加载，否则按 emoji/短文本显示。
 */
@Composable
fun FriendAvatar(
    avatar: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val context = LocalContext.current
    val file = remember(avatar) {
        AvatarRefs.fileName(avatar)
            ?.let { name -> File(File(context.filesDir, AvatarRefs.DIR), name) }
            ?.takeIf { it.isFile }
    }
    if (file != null) {
        AsyncImage(
            model = file,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            val text = AvatarRefs.displayText(avatar)
            val isEmoji = text.length <= 2 && text.any { it.code > 0x2000 }
            Text(text = text, fontSize = (size.value * if (isEmoji) 0.5f else 0.36f).sp)
        }
    }
}
