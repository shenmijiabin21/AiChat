package com.aichat.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass

/**
 * 悬浮「胶囊」底部导航：玻璃胶囊背景 + 透明高亮选中项（发光光晕 + 亮蓝图标/文字），支持角标。
 * 选中/取消时用弹簧动画驱动：图标缩放、光晕渐显、颜色渐变。
 */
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
    val style = LocalGlassStyle.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .glass(RoundedCornerShape(33.dp), strong = true, elevation = 16.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            tabs.forEach { tab ->
                val selected = tab.route == currentRoute
                val progress by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
                    label = "tabProgress",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1f else 0.9f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
                    label = "tabIconScale",
                )
                val selectedColor = style.accent2
                val iconTint by animateColorAsState(
                    targetValue = if (selected) selectedColor else style.textPrimary.copy(alpha = 0.68f),
                    animationSpec = tween(220),
                    label = "tabIconTint",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (selected) selectedColor else style.textPrimary.copy(alpha = 0.68f),
                    animationSpec = tween(220),
                    label = "tabLabelColor",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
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
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .scale(0.92f + 0.08f * progress)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            style.accent.copy(alpha = 0.32f * progress),
                                            style.accent.copy(alpha = 0f),
                                        ),
                                    ),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(23.dp)
                                    .scale(iconScale),
                            )
                        }
                    }
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = labelColor,
                    )
                }
            }
        }
    }
}

/** 圆形玻璃图标按钮（返回、更多等）。 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    tint: Color = LocalGlassStyle.current.textPrimary,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 42.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .glass(CircleShape, strong = true, elevation = 4.dp),
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun GlassBackButton(onBack: () -> Unit) {
    GlassIconButton(
        onClick = onBack,
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = "返回",
    )
}
