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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 玻璃拟态（glassmorphism）设计令牌：半透明磨砂卡片 + 细白描边 + 柔和彩色光斑背景。
 * 真正的背景模糊在 Compose 里代价高且兼容性差，这里用半透明渐变 + 光斑背景达到同样的通透观感。
 */
@Immutable
data class GlassStyle(
    val isDark: Boolean,
    val backdrop: List<Color>,
    val blobs: List<Color>,
    val surface: Brush,
    val surfaceStrong: Brush,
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
    val shadow: Color,
)

private fun verticalBrush(vararg colors: Pair<Float, Color>): Brush =
    Brush.verticalGradient(*colors)

val LightGlassStyle: GlassStyle = GlassStyle(
    isDark = false,
    backdrop = listOf(Color(0xFFF2F8F7), Color(0xFFEDF3FC)),
    blobs = listOf(
        Color(0x995EEAD4), // 左上 青绿
        Color(0x8F93C5FD), // 右上 天蓝
        Color(0x77C4B5FD), // 中部 淡紫
        Color(0x88FBCFE8), // 左下 粉
        Color(0x88FDE68A), // 右下 暖黄
    ),
    surface = verticalBrush(0f to Color.White.copy(alpha = 0.80f), 1f to Color.White.copy(alpha = 0.50f)),
    surfaceStrong = verticalBrush(0f to Color.White.copy(alpha = 0.92f), 1f to Color.White.copy(alpha = 0.72f)),
    border = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.35f)),
        start = Offset.Zero,
        end = Offset(600f, 600f),
    ),
    chip = Color.White.copy(alpha = 0.62f),
    divider = Color(0x140F2A2A),
    textPrimary = Color(0xFF0F2A2A),
    textSecondary = Color(0xFF4B6470),
    accent = Color(0xFF0D9488),
    accent2 = Color(0xFF14B8A6),
    onAccent = Color.White,
    danger = Color(0xFFDC2626),
    badge = Color(0xFFEF4444),
    shadow = Color(0x1A0F2A2A),
)

val DarkGlassStyle: GlassStyle = GlassStyle(
    isDark = true,
    backdrop = listOf(Color(0xFF0A1220), Color(0xFF0E1A2B)),
    blobs = listOf(
        Color(0x660D9488),
        Color(0x661D4ED8),
        Color(0x557C3AED),
        Color(0x440E7490),
        Color(0x44DB2777),
    ),
    surface = verticalBrush(0f to Color(0xB31B2738), 1f to Color(0x661B2738)),
    surfaceStrong = verticalBrush(0f to Color(0xCC1B2738), 1f to Color(0x991B2738)),
    border = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.05f)),
        start = Offset.Zero,
        end = Offset(600f, 600f),
    ),
    chip = Color.White.copy(alpha = 0.10f),
    divider = Color.White.copy(alpha = 0.08f),
    textPrimary = Color(0xFFE8F1F5),
    textSecondary = Color(0xFF9DB2C2),
    accent = Color(0xFF2DD4BF),
    accent2 = Color(0xFF5EEAD4),
    onAccent = Color(0xFF042F2E),
    danger = Color(0xFFF87171),
    badge = Color(0xFFF87171),
    shadow = Color(0x80000000),
)

val LocalGlassStyle = staticCompositionLocalOf { LightGlassStyle }

/** 玻璃卡片修饰：柔和投影 + 半透明渐变填充 + 细亮描边。 */
@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    elevation: Dp = 10.dp,
): Modifier {
    val style = LocalGlassStyle.current
    return this
        .shadow(elevation, shape, clip = false, ambientColor = style.shadow, spotColor = style.shadow)
        .clip(shape)
        .background(if (strong) style.surfaceStrong else style.surface, shape)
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

/** 玻璃背景：柔和底色渐变 + 多个大尺寸径向光斑（边缘渐隐），衬托前景的磨砂卡片。 */
@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = LocalGlassStyle.current
    val base = Brush.verticalGradient(style.backdrop)
    Box(modifier.fillMaxSize().background(base)) {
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
            blob(style.blobs[0], 0.08f, 0.08f, 0.62f)
            blob(style.blobs[1], 0.95f, 0.12f, 0.58f)
            blob(style.blobs[2], 0.55f, 0.42f, 0.55f)
            blob(style.blobs[3], 0.05f, 0.78f, 0.60f)
            blob(style.blobs[4], 0.95f, 0.9f, 0.55f)
            blob(style.blobs[0], 0.75f, 0.62f, 0.35f)
        }
        content()
    }
}
