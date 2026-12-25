package com.aichat.app.ui.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// 到圆角矩形边界的距离控制折射率。向内取样，玻璃边缘呈凸透镜效果，中心不扭曲。
private const val LENS = """
uniform shader backdrop;
uniform float2 bounds;
uniform float radius;
uniform float bevel;
half4 main(float2 p) {
    float2 center = bounds * 0.5;
    float2 v = p - center;
    float2 q = abs(v) - center + radius;
    float2 arc = max(q, float2(0.0));
    float distanceIn = radius - length(arc) - min(max(q.x, q.y), 0.0);
    float edge = 1.0 - smoothstep(0.0, bevel, distanceIn);
    float2 normal = sign(v) * arc / max(length(arc), 0.001);
    float2 sampleAt = clamp(p - normal * edge * edge * bevel * 1.35,
                           float2(0.5), bounds - 0.5);
    half4 pixel = backdrop.eval(sampleAt);
    float shine = max(dot(normal, float2(-0.52,-0.85)), 0.0);
    return mix(pixel, half4(0.78,0.93,1.0,1.0), half(edge * (0.09 + 0.36 * shine)));
}
"""

@RequiresApi(33)
@Composable
private fun Modifier.refract(source: GlassSource, radius: Dp): Modifier {
    val shader = remember { runCatching { RuntimeShader(LENS) }.getOrNull() } ?: return this
    val lens = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInRoot() }
        .drawWithCache {
            val corner = minOf(radius.toPx(), size.minDimension / 2f)
            shader.setFloatUniform("bounds", size.width, size.height)
            shader.setFloatUniform("radius", corner)
            shader.setFloatUniform("bevel", minOf(14.dp.toPx(), corner * .72f).coerceAtLeast(1f))
            lens.renderEffect = android.graphics.RenderEffect
                .createRuntimeShaderEffect(shader, "backdrop").asComposeRenderEffect()
            onDrawBehind {
                val shift = source.origin - origin
                lens.record {
                    translate(shift.x, shift.y) { drawLayer(source.layer) }
                }
                drawLayer(lens)
            }
        }
}

/** 导航、输入和独立操作按钮才创建局部折射层，不给滚动列表逐行分配着色器。 */
@Composable
fun Modifier.liquidGlass(radius: Dp = 36.dp, elevation: Dp = 6.dp): Modifier {
    val style = LocalGlassStyle.current
    val source = LocalGlassSource.current
    val shape = RoundedCornerShape(radius)
    val dark = style.isDark
    val base = if (source == null) .84f else .46f
    val tint = (base * style.opacityScale).coerceIn(if (source == null) .68f else .26f, .95f)
    val rim = Brush.linearGradient(
        0f to Color.White, .27f to Color(0xAAD8FFFF),
        .48f to Color(0x5582ACFF), .78f to Color(0xB4C3BFFF), 1f to Color.White,
    )
    val fill = Brush.verticalGradient(
        0f to style.surfaceTop.copy(alpha = tint),
        .54f to style.surfaceBottom.copy(alpha = tint * .85f),
        1f to style.surfaceTop.copy(alpha = tint),
    )
    val clipped = shadow(
        if (style.lowPower) 0.dp else elevation, shape, clip = false,
        ambientColor = style.shadow, spotColor = style.shadow,
    ).clip(shape)
    val lens = if (Build.VERSION.SDK_INT >= 33 && source != null) clipped.refract(source, radius) else clipped
    return lens.background(fill)
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) .21f else .65f),
                .20f to Color.White.copy(alpha = .04f),
                .63f to Color.Transparent,
                1f to Color(0x3066BAFF),
            ),
        )
        .border(1.dp, rim, shape)
        .touchGlint()
}

/** 只观察按下位置，编辑、选字、长按、滚动等手势仍由原控件处理。 */
@Composable
fun Modifier.touchGlint(): Modifier {
    if (LocalGlassStyle.current.lowPower) return this
    val progress = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var contact by remember { mutableStateOf(Offset.Zero) }
    return pointerInput(Unit) {
        awaitEachGesture {
            contact = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
            scope.launch {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(480))
            }
        }
    }.drawWithContent {
        val t = progress.value
        if (t < 1f) {
            val x = contact.x + (size.width * .5f - contact.x) * t
            val spot = Offset(x, contact.y * (1f - t))
            val r = size.height * (.45f + 1.4f * t)
            if (r > 0f) drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = .37f * (1f - t)), Color.Transparent), spot, r),
                radius = r, center = spot,
            )
        }
        drawContent()
    }
}

/** 高饱和度的主操作与自己发送的消息使用同一种深蓝衬底，确保白字对比度。 */
fun Modifier.blueGlass(shape: Shape, tint: Color = Color(0xFF3557EB)): Modifier = clip(shape)
    .background(
        Brush.linearGradient(
            listOf(Color(0xFF235DE7), Color(0xFF343FCB), Color(0xFF503AD5)),
        ),
    )
    .background(tint.copy(alpha = .30f))
    .background(Brush.verticalGradient(0f to Color(0x55CBFCFF), .18f to Color.Transparent, 1f to Color(0x1F498BFF)))
    .border(1.dp, Brush.linearGradient(listOf(Color(0xDDC9FFFF), Color(0x448CBDFF), Color(0xB3BBAAFF))), shape)
