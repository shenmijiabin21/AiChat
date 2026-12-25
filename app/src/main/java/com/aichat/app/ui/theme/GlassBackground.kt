package com.aichat.app.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

/** 只记录壁纸层。文字、输入光标和其他玻璃控件不参与折射采样。 */
internal class GlassSource(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

internal val LocalGlassSource = staticCompositionLocalOf<GlassSource?> { null }

@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    image: File? = LocalGlassStyle.current.backdropImage,
    inheritGlobal: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = LocalGlassStyle.current
    val inherit = inheritGlobal && (image == null || image == style.backdropImage)
    val source = when {
        inherit -> LocalGlassSource.current
        Build.VERSION.SDK_INT >= 33 && !style.lowPower && LocalView.current.isHardwareAccelerated -> {
            val layer = rememberGraphicsLayer()
            remember(layer) { GlassSource(layer) }
        }
        else -> null
    }
    Box(modifier.fillMaxSize()) {
        if (!inherit) {
            val capture = if (source == null) Modifier else Modifier
                .onGloballyPositioned { source.origin = it.positionInRoot() }
                .drawWithContent {
                    source.layer.record { this@drawWithContent.drawContent() }
                    drawLayer(source.layer)
                }
            Box(Modifier.matchParentSize().then(capture).background(style.backdrop.first())) {
                if (image == null) {
                    // 保留丝带的细亮边。照片使用完整的用户模糊半径。
                    RibbonBackdrop(style, Modifier.matchParentSize().blur(style.blurRadius * .10f))
                } else {
                    AsyncImage(
                        model = image, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize().blur(style.blurRadius),
                    )
                    Box(Modifier.matchParentSize().background(style.imageScrim))
                }
            }
        }
        CompositionLocalProvider(LocalGlassSource provides source) {
            content()
        }
    }
}

/** 贝塞尔曲线沿屏幕比例排布，全部画笔和路径只在尺寸、配色变化时重建。 */
@Composable
internal fun RibbonBackdrop(style: GlassStyle, modifier: Modifier = Modifier, splash: Boolean = false) {
    Box(modifier.background(Brush.verticalGradient(style.backdrop)).drawWithCache {
        val w = size.width
        val h = size.height
        val dark = style.isDark
        val ice = if (dark) Color(0xFF148DFF) else Color(0xFF61DEFF)
        val iris = if (dark) Color(0xFF7252EF) else Color(0xFFAC95FF)
        val mist = Brush.radialGradient(
            listOf(ice.copy(alpha = if (dark) .20f else .31f), ice.copy(alpha = 0f)),
            Offset(w * .95f, h * .08f), w * .80f,
        )
        val dusk = Brush.radialGradient(
            listOf(iris.copy(alpha = if (dark) .23f else .30f), iris.copy(alpha = 0f)),
            Offset(w * .15f, h * .90f), w * .73f,
        )
        val ridge = Path().apply {
            moveTo(-w * .12f, h * .14f)
            cubicTo(w * .32f, h * .26f, w * .49f, -h * .08f, w * 1.13f, -h * .13f)
        }
        val fold = Path().apply {
            addPath(ridge)
            cubicTo(w * .69f, -h * .05f, w * .56f, h * .28f, -w * .12f, h * .14f)
            close()
        }
        val crest = Path().apply {
            moveTo(-w * .06f, h * .24f)
            cubicTo(w * .32f, h * .09f, w * .67f, -h * .10f, w * 1.1f, h * .055f)
            cubicTo(w * .72f, -h * .042f, w * .51f, h * .082f, -w * .06f, h * .24f)
            close()
        }
        val spectrum = Brush.linearGradient(
            0f to iris.copy(alpha = .04f), .25f to ice.copy(alpha = .45f),
            .56f to Color(0x303D6DFF), .8f to ice.copy(alpha = .45f), 1f to ice.copy(alpha = 0f),
            start = Offset(0f, h * .14f), end = Offset(w, -h * .12f),
        )
        val violet = Brush.horizontalGradient(
            0f to iris.copy(alpha = 0f), .4f to iris.copy(alpha = .16f),
            .78f to iris.copy(alpha = .40f), 1f to iris.copy(alpha = 0f),
        )
        val edge = Brush.horizontalGradient(
            0f to Color.Transparent, .22f to ice, .43f to Color.Transparent,
            .72f to if (dark) Color(0xFF64DFFF) else Color.White, 1f to Color.Transparent,
        )
        val bands = if (splash) listOf(.72f) else listOf(.07f, .45f, .88f)
        val glow = if (style.lowPower) emptyList() else listOf(26, 13, 6, 3).map { Stroke(it.dp.toPx()) }
        val glint = Stroke(1.2.dp.toPx())
        onDrawBehind {
            if (!splash) drawRect(mist)
            drawRect(dusk)
            bands.forEachIndexed { index, y ->
                translate(top = h * y) {
                    val strength = if (index == 1) .55f else .88f
                    drawPath(crest, violet, alpha = strength)
                    drawPath(fold, spectrum, alpha = strength)
                    for (stroke in glow) {
                        drawPath(ridge, edge, alpha = .085f * strength, style = stroke)
                    }
                    drawPath(ridge, edge, alpha = strength, style = glint)
                }
            }
        }
    })
}
