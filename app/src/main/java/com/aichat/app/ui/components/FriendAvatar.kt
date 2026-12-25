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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.aichat.app.data.avatar.AvatarRefs
import java.io.File

/** 文字头像的渐变底色（紫 / 蓝 / 粉 / 青），按内容稳定选取。 */
private val AvatarGradients: List<List<Color>> = listOf(
    listOf(Color(0xFFB7A6FF), Color(0xFF7C5CFF)),
    listOf(Color(0xFF8FC5FF), Color(0xFF3B6CF6)),
    listOf(Color(0xFFFFB3D1), Color(0xFFD066E7)),
    listOf(Color(0xFF9BE7FF), Color(0xFF4B7BFF)),
    listOf(Color(0xFFC9B8FF), Color(0xFF6C7BFF)),
)

fun avatarGradient(seed: String): List<Color> {
    val index = ((seed.hashCode() % AvatarGradients.size) + AvatarGradients.size) % AvatarGradients.size
    return AvatarGradients[index]
}

/**
 * 统一头像：Friend.avatar 指向已保存的图片文件时用 Coil 加载，否则按 emoji/短文本显示在渐变圆底上。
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
                .background(avatarGradient(avatar).first()),
        )
    } else {
        val text = AvatarRefs.displayText(avatar)
        val isEmoji = text.length <= 2 && text.any { it.code > 0x2000 }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(avatarGradient(text))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontSize = (size.value * if (isEmoji) 0.5f else 0.38f).sp,
                color = Color.White,
            )
        }
    }
}
