package com.aichat.app.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.R
import com.aichat.app.ui.theme.GlassBackground
import com.aichat.app.ui.theme.LocalGlassStyle
import kotlinx.coroutines.delay

/**
 * 应用内玻璃启动动画：覆盖在首帧之上，播放约 1.5 秒后淡出。
 * 由系统 SplashScreen 结束后的第一帧衔接进来，保证「系统启动屏 → 应用内动画」视觉连续。
 */
@Composable
fun GlassSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalGlassStyle.current
    val logoScale = remember { Animatable(0.72f) }
    val halo = rememberInfiniteTransition(label = "halo")
    val haloScale by halo.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "haloScale",
    )
    val haloAlpha by halo.animateFloat(
        initialValue = 0.42f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "haloAlpha",
    )
    val halo2Scale by halo.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(650),
        ),
        label = "halo2Scale",
    )

    LaunchedEffect(Unit) {
        logoScale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessLow))
        delay(900)
        onFinished()
    }

    // 整体淡出由外层控制：这里用自身的 alpha 动画，从 1 到 0 后再回调会重叠，因此改为让外层包一个淡出动画。
    Box(modifier.fillMaxSize()) {
        // 不透明背景（复用与主界面相同的光斑背景，避免过渡闪烁）
        GlassBackground {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        // 两圈向外扩散的光晕环
                        Canvas(Modifier.size(190.dp).scale(haloScale)) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(style.accent.copy(alpha = haloAlpha), style.accent.copy(alpha = 0f)),
                                    center = center,
                                    radius = size.minDimension / 2f,
                                ),
                                radius = size.minDimension / 2f,
                            )
                        }
                        Canvas(Modifier.size(170.dp).scale(halo2Scale)) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(style.accent2.copy(alpha = haloAlpha * 0.8f), style.accent2.copy(alpha = 0f)),
                                    center = center,
                                    radius = size.minDimension / 2f,
                                ),
                                radius = size.minDimension / 2f,
                            )
                        }
                        GlassLogoBadge(Modifier.scale(logoScale.value))
                    }
                    Text(
                        text = "AI 好友",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = style.textPrimary,
                        modifier = Modifier
                            .padding(top = 26.dp)
                            .alpha(logoScale.value),
                    )
                    Text(
                        text = "和你的 AI 伙伴聊聊天",
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                        color = style.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .alpha(logoScale.value),
                    )
                }
            }
        }
    }
}

/** 玻璃圆盘徽标：渐变底 + 亮边 + 高光 + 内部白色气泡（与启动器图标一致的视觉）。 */
@Composable
private fun GlassLogoBadge(modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(108.dp)
            .shadow(24.dp, shape, clip = false, ambientColor = style.shadow, spotColor = style.accent.copy(alpha = 0.5f))
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF63E6D2), Color(0xFF3CC8EC), Color(0xFF5E8CF7)),
                    start = Offset(0f, 0f),
                    end = Offset(600f, 600f),
                ),
                shape,
            )
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.15f)),
                    start = Offset.Zero,
                    end = Offset(400f, 400f),
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 顶部玻璃高光
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)),
                    center = Offset(size.width * 0.3f, size.height * 0.2f),
                    radius = size.minDimension * 0.45f,
                ),
                radius = size.minDimension * 0.45f,
                center = Offset(size.width * 0.3f, size.height * 0.2f),
            )
        }
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(108.dp),
        )
    }
}
