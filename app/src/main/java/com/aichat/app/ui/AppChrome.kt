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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.ui.theme.glass

/**
 * 移植自 iOS 的悬浮「胶囊」底部导航：胶囊背景是玻璃，选中项是白色小胶囊 + 主色图标，支持角标。
 * 选中/取消时用弹簧动画驱动：图标胶囊放大回落、颜色渐变、文字颜色过渡。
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
    val style = com.aichat.app.ui.theme.LocalGlassStyle.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .glass(RoundedCornerShape(32.dp), strong = true, elevation = 16.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            tabs.forEach { tab ->
                val selected = tab.route == currentRoute
                // 选中态进度：弹簧动画驱动缩放与颜色过渡
                val progress by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
                    label = "tabProgress",
                )
                val pillScale by animateFloatAsState(
                    targetValue = if (selected) 1f else 0.74f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
                    label = "tabPillScale",
                )
                val iconTint by animateColorAsState(
                    targetValue = if (selected) style.accent else style.textSecondary,
                    animationSpec = tween(220),
                    label = "tabIconTint",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (selected) style.textPrimary else style.textSecondary,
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
                                .size(36.dp)
                                .scale(pillScale)
                                .clip(CircleShape)
                                .then(
                                    if (progress > 0.01f) {
                                        Modifier
                                            .glass(CircleShape, strong = true, elevation = 2.dp)
                                            .background(
                                                Color.White.copy(alpha = 0.35f * progress),
                                                CircleShape,
                                            )
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .scale(0.9f + 0.1f * progress),
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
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
    tint: Color = com.aichat.app.ui.theme.LocalGlassStyle.current.textPrimary,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .glass(CircleShape, strong = true, elevation = 2.dp),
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
