package com.aichat.app.ui.me

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.aichat.app.data.background.BackgroundRefs
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import kotlin.math.roundToInt

@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    val opacityDraft by viewModel.glassOpacityDraft.collectAsState()
    val blurDraft by viewModel.glassBlurDraft.collectAsState()
    val importing by viewModel.isImportingBackground.collectAsState()
    val message by viewModel.message.collectAsState()
    val style = LocalGlassStyle.current
    val context = LocalContext.current

    val shownOpacity = opacityDraft ?: settings.glassOpacity
    val shownBlur = blurDraft ?: settings.glassBlur

    val pickBackground = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.pickChatBackground(uri) }

    val hasBackground = settings.chatBackground.isNotBlank()
    val backgroundFile = remember(settings.chatBackground) {
        BackgroundRefs.resolve(context, settings.chatBackground)
    }

    Column(Modifier.fillMaxSize()) {
        GlassNavBar(title = "主题与外观", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 聊天背景卡片
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), elevation = 8.dp).padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).background(style.accent.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, tint = style.accent, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("聊天背景", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                            Text(
                                if (hasBackground) "已使用自定义背景" else "当前使用默认渐变背景",
                                style = MaterialTheme.typography.labelMedium,
                                color = style.textSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    // 背景预览
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (backgroundFile == null) {
                                    Brush.linearGradient(listOf(Color(0xFF3B4FD8), Color(0xFF7A4CE0)))
                                } else {
                                    Brush.linearGradient(listOf(style.surfaceTop, style.surfaceBottom))
                                }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (backgroundFile != null) {
                            AsyncImage(
                                model = backgroundFile,
                                contentDescription = "聊天背景预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        } else {
                            Text("默认极光渐变", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .glass(RoundedCornerShape(18.dp), strong = true, elevation = 2.dp)
                                .clickable(enabled = !importing) {
                                    pickBackground.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Filled.Upload, contentDescription = null, tint = style.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (importing) "处理中…" else if (hasBackground) "更换背景" else "上传背景图",
                                color = style.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        if (hasBackground) {
                            Row(
                                modifier = Modifier
                                    .glass(RoundedCornerShape(18.dp), strong = true, elevation = 2.dp)
                                    .clickable { viewModel.clearChatBackground() }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = style.textSecondary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("恢复默认", color = style.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // 玻璃效果卡片
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), elevation = 8.dp).padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).background(style.accent.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Layers, contentDescription = null, tint = style.accent, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("玻璃效果", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                            Text("调整卡片通透度与背景模糊", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    // 透明度
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Layers, contentDescription = null, tint = style.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("玻璃透明度", color = style.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${(shownOpacity * 100).roundToInt()}%", color = style.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = shownOpacity,
                        onValueChange = viewModel::setGlassOpacity,
                        valueRange = AppSettings.MIN_GLASS_OPACITY..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = style.accent,
                            activeTrackColor = style.accent,
                            inactiveTrackColor = style.textSecondary.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "越大越不透明，越小越通透",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )

                    // 模糊
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.BlurOn, contentDescription = null, tint = style.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("背景模糊程度", color = style.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${shownBlur.roundToInt()} dp", color = style.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = shownBlur,
                        onValueChange = viewModel::setGlassBlur,
                        valueRange = 0f..AppSettings.MAX_GLASS_BLUR,
                        colors = SliderDefaults.colors(
                            thumbColor = style.accent,
                            activeTrackColor = style.accent,
                            inactiveTrackColor = style.textSecondary.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "模糊作用于背景图与光斑，越大越朦胧",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.textSecondary,
                    )
                }
            }

            // 实时效果示例
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), elevation = 8.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("实时预览", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                    Text(
                        "这是一张玻璃卡片，会随透明度与模糊设置实时变化。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = style.textPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(0xFF5B8CFF), Color(0xFF9A7BFF)))),
                        )
                        Box(
                            Modifier
                                .glass(RoundedCornerShape(16.dp), strong = true, elevation = 2.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("示例气泡", fontSize = 12.sp, color = style.textPrimary)
                        }
                    }
                }
            }

            message?.let { text ->
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(18.dp), elevation = 0.dp)
                            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text, style = MaterialTheme.typography.bodySmall, color = style.textPrimary, modifier = Modifier.weight(1f))
                        Text(
                            "知道了",
                            color = style.accent,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable { viewModel.consumeMessage() }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
