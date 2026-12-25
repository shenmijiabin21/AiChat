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
import com.aichat.app.data.datastore.AppSettings
import java.io.File

// 调色板与 Glass.kt 中的玻璃令牌保持一致：蓝紫主色 + 玻璃表面。
private val LightColors = lightColorScheme(
    primary = Color(0xFF1555DC),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5FF),
    onPrimaryContainer = Color(0xFF14235C),
    secondary = Color(0xFF465671),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E8FF),
    onSecondaryContainer = Color(0xFF1B2450),
    background = Color(0xFFE3F1FF),
    onBackground = Color(0xFF0A1836),
    surface = Color.White,
    onSurface = Color(0xFF0A1836),
    surfaceVariant = Color(0xFFE6EAFF),
    onSurfaceVariant = Color(0xFF465671),
    surfaceContainer = Color(0xFFF2F4FF),
    outline = Color(0xFFB7BFE0),
    outlineVariant = Color(0xFFD5DAF5),
    error = Color(0xFFBB3045),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF91CDFF),
    onPrimary = Color(0xFF082351),
    primaryContainer = Color(0xFF2A3C8C),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFB8C9E3),
    onSecondary = Color(0xFF0B1230),
    secondaryContainer = Color(0xFF253158),
    onSecondaryContainer = Color(0xFFE2E8FF),
    background = Color(0xFF0A142D),
    onBackground = Color(0xFFF2F5FF),
    surface = Color(0xFF101E39),
    onSurface = Color(0xFFF2F5FF),
    surfaceVariant = Color(0xFF202B52),
    onSurfaceVariant = Color(0xFFB8C9E3),
    surfaceContainer = Color(0xFF101838),
    outline = Color(0xFF3C4A78),
    outlineVariant = Color(0xFF2A3560),
    error = Color(0xFFFF7B81),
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
    glassOpacity: Float = AppSettings.DEFAULT_GLASS_OPACITY,
    glassBlur: Float = AppSettings.DEFAULT_GLASS_BLUR,
    backdropImage: File? = null,
    lowPower: Boolean = false,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scaledDensity = remember(density, fontScale) {
        Density(density.density, density.fontScale * fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE))
    }
    val glass = remember(darkTheme, glassOpacity, glassBlur, backdropImage, lowPower) {
        glassStyleFor(
            dark = darkTheme,
            opacity = glassOpacity,
            blur = glassBlur,
            backdropImage = backdropImage,
            defaultOpacity = AppSettings.DEFAULT_GLASS_OPACITY,
            lowPower = lowPower,
        )
    }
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
