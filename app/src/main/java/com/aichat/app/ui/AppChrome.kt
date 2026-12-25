package com.aichat.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.liquidGlass
import kotlin.math.abs
import kotlin.math.sin

data class GlassTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
)

@Composable
fun GlassTabBar(
    tabs: List<GlassTab>,
    currentRoute: String?,
    onSelect: (GlassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val style = LocalGlassStyle.current
    val selectedIndex = tabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val index by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (style.lowPower) tween(0) else spring(dampingRatio = .78f, stiffness = 430f),
        label = "selectedTab",
    )
    Box(
        modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .liquidGlass(44.dp, elevation = 12.dp)
            .padding(5.dp),
    ) {
        // 共用一个滑动透镜。移动时沿水平方向略微拉长，文字和未读角标保持原位。
        Box(Modifier.matchParentSize().drawWithCache {
            val slot = size.width / tabs.size
            val fill = Brush.verticalGradient(
                if (style.isDark) listOf(Color(0x994681CB), Color(0x88345EA6), Color(0xB3115291))
                else listOf(Color(0xF2FFFFFF), Color(0x909CD9FF), Color(0xBB73CEFF)),
            )
            val rim = Brush.verticalGradient(listOf(Color.White, Color(0x55B8F1FF), Color(0xDDFFFFFF)))
            val edge = Stroke(1.3.dp.toPx())
            val radius = CornerRadius(size.height / 2f)
            onDrawBehind {
                val position = if (layoutDirection == LayoutDirection.Ltr) index else tabs.lastIndex - index
                val stretch = abs(sin(position * Math.PI)).toFloat() * slot * .07f
                val lens = Size(slot + stretch * 2, size.height)
                translate(left = slot * position - stretch) {
                    drawRoundRect(fill, size = lens, cornerRadius = radius)
                    drawRoundRect(rim, size = lens, cornerRadius = radius, style = edge)
                    val flare = Offset(lens.width * .32f, 0f)
                    val r = size.height * .44f
                    drawCircle(Brush.radialGradient(listOf(Color(0x9AFFFFFF), Color.Transparent), flare, r), r, flare)
                }
            }
        })
        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { tab ->
                val selected = tab.route == currentRoute
                val tint by animateColorAsState(
                    if (selected) {
                        if (style.isDark) Color(0xFFDDFAFF) else style.accent
                    } else style.textPrimary,
                    tween(if (style.lowPower) 0 else 190),
                    label = "tabTint",
                )
                Column(
                    modifier = Modifier.weight(1f).clip(CircleShape)
                        .selectable(selected = selected, role = Role.Tab) { onSelect(tab) }
                        .heightIn(min = 52.dp).padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    BadgedBox(
                        badge = {
                            if (tab.badgeCount > 0) {
                                Badge(containerColor = style.badge, contentColor = Color.White) {
                                    Text(if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(), fontSize = 10.sp)
                                }
                            }
                        },
                    ) {
                        Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        tab.label, color = tint, fontSize = 12.sp, lineHeight = 17.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    tint: Color = LocalGlassStyle.current.textPrimary,
    enabled: Boolean = true,
    size: Dp = 42.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size).liquidGlass(size / 2, elevation = 4.dp),
    ) {
        Icon(
            icon, contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = .45f),
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
fun GlassBackButton(onBack: () -> Unit) {
    GlassIconButton(onClick = onBack, icon = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
}
