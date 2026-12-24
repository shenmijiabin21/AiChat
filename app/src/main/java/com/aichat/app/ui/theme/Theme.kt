package com.aichat.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 调色板与 Glass.kt 中的玻璃令牌保持一致：青色主色 + 玻璃表面。
private val LightColors = lightColorScheme(
    primary = Color(0xFF0D9488),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB2F5EA),
    onPrimaryContainer = Color(0xFF0B3B36),
    secondary = Color(0xFF4B6470),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9F0EC),
    onSecondaryContainer = Color(0xFF123B36),
    background = Color(0xFFF0F6F6),
    onBackground = Color(0xFF0F2A2A),
    surface = Color.White,
    onSurface = Color(0xFF0F2A2A),
    surfaceVariant = Color(0xFFE6F0EF),
    onSurfaceVariant = Color(0xFF4B6470),
    surfaceContainer = Color(0xFFF4F9F9),
    outline = Color(0xFFB9CBC9),
    outlineVariant = Color(0xFFD5E3E1),
    error = Color(0xFFDC2626),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF115E59),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFF9DB2C2),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF26374A),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF0A1220),
    onBackground = Color(0xFFE8F1F5),
    surface = Color(0xFF162232),
    onSurface = Color(0xFFE8F1F5),
    surfaceVariant = Color(0xFF1E2D40),
    onSurfaceVariant = Color(0xFF9DB2C2),
    surfaceContainer = Color(0xFF13202F),
    outline = Color(0xFF3A4E63),
    outlineVariant = Color(0xFF2A3B4E),
    error = Color(0xFFF87171),
)

private val GlassTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.1.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

private val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

@Composable
fun AiChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scaledDensity = remember(density, fontScale) {
        Density(density.density, density.fontScale * fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE))
    }
    val glass = if (darkTheme) DarkGlassStyle else LightGlassStyle
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalGlassStyle provides glass,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = GlassTypography,
            shapes = GlassShapes,
            content = content,
        )
    }
}

const val MIN_FONT_SCALE = 0.85f
const val MAX_FONT_SCALE = 1.3f
