package com.aichat.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File

/** 阅读表面与交互玻璃共用一套明暗、对比度和节能设置。 */
@Immutable
data class GlassStyle(
    val isDark: Boolean,
    val lowPower: Boolean = false,
    val backdrop: List<Color>,
    /** 背景图上的压暗/提亮遮罩，保证前景文字可读。 */
    val imageScrim: Color,
    /** 卡片基础不透明度（未叠加用户设置前的缺省值），实际值按 opacityScale 缩放。 */
    val surfaceAlpha: Float,
    val surfaceStrongAlpha: Float,
    val surfaceTop: Color,
    val surfaceBottom: Color,
    val border: Brush,
    val chip: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accent2: Color,
    val onAccent: Color,
    val danger: Color,
    val badge: Color,
    val success: Color,
    val shadow: Color,
    /** 用户可调：卡片不透明度倍率（相对默认值）。 */
    val opacityScale: Float = 1f,
    /** 用户可调：背景模糊半径（dp）。 */
    val blurRadius: Dp = 14.dp,
    /** 用户上传的背景图（已解析为本地文件）；null 时使用默认流光背景。 */
    val backdropImage: File? = null,
)

val LightGlassStyle: GlassStyle = GlassStyle(
    isDark = false,
    backdrop = listOf(Color(0xFFE3F1FF), Color(0xFFF4F6FF), Color(0xFFDAEBFF)),
    imageScrim = Color(0xA6F2F7FF),
    surfaceAlpha = 0.62f,
    surfaceStrongAlpha = 0.85f,
    surfaceTop = Color.White,
    surfaceBottom = Color(0xFFF0F6FF),
    border = Brush.linearGradient(
        0f to Color.White, .36f to Color(0x99FFFFFF),
        .70f to Color(0x66ACCEFC), 1f to Color.White,
    ),
    chip = Color(0xA6FFFFFF),
    divider = Color(0x140F1738),
    textPrimary = Color(0xFF0A1836),
    textSecondary = Color(0xFF465671),
    accent = Color(0xFF1555DC),
    accent2 = Color(0xFF7C5CFF),
    onAccent = Color.White,
    danger = Color(0xFFBB3045),
    badge = Color(0xFF1555DC),
    success = Color(0xFF087450),
    shadow = Color(0x1A18224A),
)

val DarkGlassStyle: GlassStyle = GlassStyle(
    isDark = true,
    backdrop = listOf(Color(0xFF0A142D), Color(0xFF060D23), Color(0xFF101B38)),
    imageScrim = Color(0xA60A132D),
    surfaceAlpha = 0.67f,
    surfaceStrongAlpha = 0.86f,
    surfaceTop = Color(0xFF273C61),
    surfaceBottom = Color(0xFF101E39),
    border = Brush.linearGradient(
        0f to Color(0x99E2FBFF), .32f to Color(0x3383CEFF),
        .70f to Color(0x14B1ACFF), 1f to Color(0x70B0CFFF),
    ),
    chip = Color(0x20C9DBFF),
    divider = Color.White.copy(alpha = 0.09f),
    textPrimary = Color(0xFFF2F5FF),
    textSecondary = Color(0xFFB8C9E3),
    accent = Color(0xFF91CDFF),
    accent2 = Color(0xFFB4ABFF),
    onAccent = Color(0xFF082351),
    danger = Color(0xFFFF7B81),
    badge = Color(0xFF2658DF),
    success = Color(0xFF3DD68C),
    shadow = Color(0x66040614),
)

val LocalGlassStyle = staticCompositionLocalOf { LightGlassStyle }

/** 按用户设置生成带自定义不透明度/模糊/背景图的玻璃令牌。 */
fun glassStyleFor(
    dark: Boolean,
    opacity: Float,
    blur: Float,
    backdropImage: File? = null,
    defaultOpacity: Float,
    lowPower: Boolean = false,
): GlassStyle {
    val base = if (dark) DarkGlassStyle else LightGlassStyle
    val scale = (opacity / defaultOpacity).coerceIn(0.2f, 1.7f)
    return base.copy(
        opacityScale = scale,
        lowPower = lowPower,
        blurRadius = blur.coerceAtLeast(0f).dp,
        backdropImage = backdropImage,
    )
}

/** 玻璃卡片修饰：柔和投影 + 半透明渐变填充 + 细亮描边。透明度随「玻璃透明度」设置缩放。 */
@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    elevation: Dp = 10.dp,
): Modifier {
    val style = LocalGlassStyle.current
    val baseAlpha = if (strong) style.surfaceStrongAlpha else style.surfaceAlpha
    val topAlpha = (baseAlpha * style.opacityScale).coerceIn(if (strong) .60f else .14f, .98f)
    val bottomAlpha = (topAlpha * 0.88f).coerceIn(0.03f, 0.94f)
    val surface = Brush.verticalGradient(
        0f to style.surfaceTop.copy(alpha = topAlpha),
        1f to style.surfaceBottom.copy(alpha = bottomAlpha),
    )
    return this
        .shadow(if (style.lowPower) 0.dp else elevation * .60f, shape, clip = false, ambientColor = style.shadow, spotColor = style.shadow)
        .clip(shape)
        .background(surface, shape)
        .border(1.dp, style.border, shape)
}

/** 只给分组首尾圆角，保持 LazyColumn 按条目回收；分隔线从头像后开始。 */
@Composable
fun Modifier.glassListRow(first: Boolean, last: Boolean, inset: Dp = 70.dp): Modifier {
    val style = LocalGlassStyle.current
    val top = if (first) 23.dp else 0.dp
    val bottom = if (last) 23.dp else 0.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val tint = style.surfaceBottom.copy(alpha = (style.surfaceAlpha * style.opacityScale).coerceIn(.42f, .96f))
    return clip(shape).background(tint).drawBehind {
        if (!last) {
            val y = size.height - .5.dp.toPx()
            drawLine(style.divider, Offset(inset.toPx(), y), Offset(size.width - 14.dp.toPx(), y), 1.dp.toPx())
        }
    }
}

/** 表单使用柔和的衬底和主色聚焦边框。 */
@Composable
fun glassTextFieldColors(): androidx.compose.material3.TextFieldColors {
    val style = LocalGlassStyle.current
    return androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        focusedBorderColor = style.accent,
        unfocusedBorderColor = style.textSecondary.copy(alpha = 0.4f),
        disabledBorderColor = style.divider,
        focusedLabelColor = style.accent,
        unfocusedLabelColor = style.textSecondary,
        disabledLabelColor = style.textSecondary.copy(alpha = 0.5f),
        cursorColor = style.accent,
        focusedTextColor = style.textPrimary,
        unfocusedTextColor = style.textPrimary,
        disabledTextColor = style.textSecondary,
        focusedPlaceholderColor = style.textSecondary,
        unfocusedPlaceholderColor = style.textSecondary.copy(alpha = 0.7f),
        focusedContainerColor = style.chip,
        unfocusedContainerColor = style.chip.copy(alpha = .10f),
        disabledContainerColor = Color.Transparent,
        focusedSupportingTextColor = style.textSecondary,
        unfocusedSupportingTextColor = style.textSecondary,
    )
}
