package com.aichat.app.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.aichat.app.R
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.RibbonBackdrop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 0–260 ms 落下，320 ms 眨眼，回弹时掠过一束光，最后 220 ms 露出已经就绪的首页。 */
@Composable
fun GlassSplashOverlay(onFinished: () -> Unit) {
    val style = LocalGlassStyle.current
    val clock = remember { Animatable(0f) }
    val blinking by remember { derivedStateOf { clock.value in 272f..384f } }
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(style.lowPower) {
        if (!style.lowPower) clock.animateTo(900f, tween(900, easing = LinearEasing))
        finish()
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = ((900f - clock.value) / 220f).coerceIn(0f, 1f) }
            .background(colorResource(R.color.window_background))
            // 过渡期间拦住触摸，不让手势落到尚不可见的会话上。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        RibbonBackdrop(
            style,
            Modifier.fillMaxSize().graphicsLayer { alpha = (clock.value / 300f).coerceAtMost(1f) },
            splash = true,
        )
        // 与 Theme.SplashScreen 的无底板 288dp 图层对齐，按同一尺寸绘制落点和涟漪。
        Box(Modifier.size(288.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val t = clock.value
                val landing = Offset(center.x, size.height * (82f / 108f + .114f))
                val impact = (t / 260f).coerceIn(0f, 1f)
                val w = size.width * (.24f + .21f * impact)
                val h = size.height * .055f
                drawOval(
                    color = style.accent.copy(alpha = .12f * impact),
                    topLeft = landing - Offset(w / 2, h / 2),
                    size = Size(w, h),
                )
                repeat(2) { i ->
                    val p = ((t - 252f - 95f * i) / 510f).coerceIn(0f, 1f)
                    if (p > 0f && p < 1f) {
                        val r = size.width * (.15f + .33f * p)
                        drawOval(
                            color = Color.White.copy(alpha = .93f * (1f - p)),
                            topLeft = landing - Offset(r, r * .14f),
                            size = Size(2 * r, r * .28f),
                            style = Stroke(1.5.dp.toPx()),
                        )
                    }
                }
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val t = clock.value
                    val fall = (t / 260f).coerceAtMost(1f)
                    val squash = sin(PI * ((t - 260f) / 130f).coerceIn(0f, 1f)).toFloat()
                    val rebound = sin(PI * ((t - 390f) / 275f).coerceIn(0f, 1f)).toFloat()
                    transformOrigin = TransformOrigin(.5f, 82f / 108f)
                    translationY = size.height * (.114f * fall * fall - .061f * rebound)
                    scaleY = 1f - .14f * squash + .035f * rebound
                    scaleX = 1f / scaleY
                },
            ) {
                Image(painterResource(R.drawable.drop_body), null, Modifier.fillMaxSize())
                if (blinking) {
                    Canvas(Modifier.fillMaxSize()) {
                        val unit = size.width / 108f
                        for (x in listOf(47f, 61f)) {
                            val lid = Path().apply {
                                moveTo((x - 3) * unit, 56 * unit)
                                quadraticTo(x * unit, 51 * unit, (x + 3) * unit, 56 * unit)
                            }
                            drawPath(lid, Color(0xFF101E55), style = Stroke(1.35f * unit, cap = StrokeCap.Round))
                        }
                    }
                } else {
                    Image(painterResource(R.drawable.drop_eyes), null, Modifier.fillMaxSize())
                }
                Canvas(Modifier.fillMaxSize()) {
                    val p = ((clock.value - 435f) / 345f).coerceIn(0f, 1f)
                    if (p == 0f || p == 1f) return@Canvas
                    val a = (1.08 - p) * PI
                    val spot = Offset(
                        center.x + size.width * .242f * cos(a).toFloat(),
                        size.height * (.54f + .185f * sin(a).toFloat()),
                    )
                    val r = size.width * .072f * sin(PI * p).toFloat()
                    drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), spot, r), r, spot)
                    drawLine(Color.White, spot - Offset(0f, r), spot + Offset(0f, r), 1.dp.toPx())
                    drawLine(Color.White, spot - Offset(r, 0f), spot + Offset(r, 0f), 1.dp.toPx())
                }
            }
        }
    }
}

/** 关于页使用和自适应图标相同的图层，按启动器可见区域裁切。 */
@Composable
fun GlassLogoBadge(modifier: Modifier = Modifier) {
    val tile = RoundedCornerShape(24)
    Box(modifier.size(88.dp).shadow(8.dp, tile).clip(tile)) {
        for (part in listOf(R.drawable.ic_launcher_background, R.drawable.drop_body, R.drawable.drop_eyes)) {
            Image(painterResource(part), null, Modifier.fillMaxSize().scale(1.42f))
        }
    }
}
