package com.aichat.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.aichat.app.data.avatar.AvatarRefs
import java.io.File

/**
 * 当前用户的头像：优先显示上传的图片，其次是自定义 emoji，否则显示昵称首字（蓝紫渐变圆底）。
 */
@Composable
fun UserAvatar(
    name: String,
    avatar: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val context = LocalContext.current
    val file = remember(avatar) {
        AvatarRefs.fileName(avatar)
            ?.let { ref -> File(File(context.filesDir, AvatarRefs.DIR), ref.substringAfter('/')) }
            ?.takeIf { it.isFile }
    }
    val initial = name.trim().take(1).ifEmpty { "我" }
    val isEmoji = avatar.isNotBlank() && !AvatarRefs.isImageRef(avatar) &&
        avatar.length <= 2 && avatar.any { it.code > 0x2000 }
    if (file != null) {
        AsyncImage(
            model = file,
            contentDescription = "我的头像",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(avatarGradient(initial).first()),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        if (isEmoji) avatarGradient(avatar) else listOf(Color(0xFF9B8CFF), Color(0xFF4C8DFF)),
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isEmoji) avatar else initial,
                fontSize = (size.value * if (isEmoji) 0.48f else 0.4f).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}
