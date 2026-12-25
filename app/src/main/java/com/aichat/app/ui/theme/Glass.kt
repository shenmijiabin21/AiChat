package com.aichat.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

/**
 * 玻璃拟态（glassmorphism）设计令牌：半透明磨砂卡片 + 细亮描边 + 深色极光背景。
 * 背景模糊作用在背景图层上（Compose 无法低成本地对卡片背后的内容做 backdrop blur，
 * 因此把背景图/光斑整体模糊，卡片用可调透明度的半透明渐变叠在上面，观感一致且兼容性好）。
 */
@Immutable
data class GlassStyle(
    val isDark: Boolean,
    val backdrop: List<Color>,
    val blobs: List<Color>,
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
    /** 用户上传的背景图（已解析为本地文件）；null 时使用默认渐变 + 光斑背景。 */
    val backdropImage: File? = null,
)

val LightGlassStyle: GlassStyle = GlassStyle(
    isDark = false,
    backdrop = listOf(Color(0xFFEDF1FF), Color(0xFFF4F2FF), Color(0xFFEAF0FF)),
    blobs = listOf(
        Color(0x998AB4FF), // 左上 蓝
        Color(0x8F9B8CFF), // 右上 淡紫
        Color(0x77F0A6FF), // 中部 粉紫
        Color(0x88A5D8FF), // 左下 天蓝
        Color(0x889CC4FF), // 右下 蓝
    ),
    imageScrim = Color(0x40FFFFFF),
    surfaceAlpha = 0.68f,
    surfaceStrongAlpha = 0.86f,
    surfaceTop = Color.White,
    surfaceBottom = Color.White,
    border = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.35f)),
        start = Offset.Zero,
        end = Offset(600f, 600f),
    ),
    chip = Color.White.copy(alpha = 0.62f),
    divider = Color(0x140F1738),
    textPrimary = Color(0xFF141A33),
    textSecondary = Color(0xFF5B6788),
    accent = Color(0xFF3B6CF6),
    accent2 = Color(0xFF7C5CFF),
    onAccent = Color.White,
    danger = Color(0xFFE5484D),
    badge = Color(0xFF3B6CF6),
    success = Color(0xFF16B364),
    shadow = Color(0x1A18224A),
)

val DarkGlassStyle: GlassStyle = GlassStyle(
    isDark = true,
    backdrop = listOf(Color(0xFF070C1E), Color(0xFF0B1330), Color(0xFF121A3E)),
    blobs = listOf(
        Color(0x883B6BFF), // 左上 蓝
        Color(0x805C4DF0), // 右上 紫
        Color(0x664B3CC8), // 中部 靛
        Color(0x5A1E4FD8), // 左下 深蓝
        Color(0x669A5CF0), // 右下 紫
    ),
    imageScrim = Color(0x66101A3A),
    surfaceAlpha = 0.55f,
    surfaceStrongAlpha = 0.78f,
    surfaceTop = Color(0xFF22315E),
    surfaceBottom = Color(0xFF141D3C),
    border = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f)),
        start = Offset.Zero,
        end = Offset(600f, 600f),
    ),
    chip = Color.White.copy(alpha = 0.10f),
    divider = Color.White.copy(alpha = 0.09f),
    textPrimary = Color(0xFFF2F5FF),
    textSecondary = Color(0xFF9FB0D4),
    accent = Color(0xFF6C8CFF),
    accent2 = Color(0xFF9A7BFF),
    onAccent = Color.White,
    danger = Color(0xFFFF7B81),
    badge = Color(0xFF4C8DFF),
    success = Color(0xFF3DD68C),
    shadow = Color(0x99040614),
)

val LocalGlassStyle = staticCompositionLocalOf { LightGlassStyle }

/** 按用户设置生成带自定义不透明度/模糊/背景图的玻璃令牌。 */
fun glassStyleFor(
    dark: Boolean,
    opacity: Float,
    blur: Float,
    backdropImage: File? = null,
    defaultOpacity: Float,
): GlassStyle {
    val base = if (dark) DarkGlassStyle else LightGlassStyle
    val scale = (opacity / defaultOpacity).coerceIn(0.2f, 1.7f)
    return base.copy(
        opacityScale = scale,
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
    val topAlpha = (baseAlpha * style.opacityScale).coerceIn(0.04f, 0.98f)
    val bottomAlpha = (topAlpha * 0.78f).coerceIn(0.03f, 0.94f)
    val surface = Brush.verticalGradient(
        0f to style.surfaceTop.copy(alpha = topAlpha),
        1f to style.surfaceBottom.copy(alpha = bottomAlpha),
    )
    return this
        .shadow(elevation, shape, clip = false, ambientColor = style.shadow, spotColor = style.shadow)
        .clip(shape)
        .background(surface, shape)
        .border(1.dp, style.border, shape)
}

/** 表单输入框的玻璃配色：透明底、主色聚焦边框、跟随主题的文字色。 */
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
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        focusedSupportingTextColor = style.textSecondary,
        unfocusedSupportingTextColor = style.textSecondary,
    )
}

/**
 * 玻璃背景：底色渐变 + 多个大尺寸径向光斑（或用户上传的图片）+ 按设置半径模糊。
 * 背景本身先模糊，再在上面叠卡片，得到磨砂观感。
 */
@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = LocalGlassStyle.current
    val base = Brush.verticalGradient(style.backdrop)
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .blur(style.blurRadius),
        ) {
            Box(Modifier.fillMaxSize().background(base))
            val image = style.backdropImage
            if (image != null) {
                // 背景图用 cover 铺满并稍微放大，避免模糊后边缘露底。
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().background(style.backdrop.first()),
                )
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    fun blob(color: Color, cx: Float, cy: Float, r: Float) {
                        val center = Offset(w * cx, h * cy)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(color, color.copy(alpha = 0f)),
                                center = center,
                                radius = w * r,
                            ),
                            radius = w * r,
                            center = center,
                        )
                    }
                    blob(style.blobs[0], 0.05f, 0.05f, 0.70f)
                    blob(style.blobs[1], 0.95f, 0.10f, 0.62f)
                    blob(style.blobs[2], 0.55f, 0.40f, 0.58f)
                    blob(style.blobs[3], 0.05f, 0.80f, 0.64f)
                    blob(style.blobs[4], 0.95f, 0.92f, 0.60f)
                    blob(style.blobs[0], 0.80f, 0.62f, 0.38f)
                }
            }
        }
        if (style.backdropImage != null) {
            Box(Modifier.fillMaxSize().background(style.imageScrim))
        }
        content()
    }
}
