package com.aichat.app.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.BuildConfig
import com.aichat.app.R
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.data.datastore.ThemeMode
import com.aichat.app.ui.GlassTabBarSpace
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.MAX_FONT_SCALE
import com.aichat.app.ui.theme.MIN_FONT_SCALE
import com.aichat.app.ui.theme.glass
import kotlin.math.roundToInt

@Composable
fun MeScreen(
    settings: AppSettings,
    onProviderClick: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    importMessage: String?,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val userNameDraft by viewModel.userNameDraft.collectAsState()
    val fontScaleDraft by viewModel.fontScaleDraft.collectAsState()
    val style = LocalGlassStyle.current
    val shownName = (userNameDraft ?: settings.userName).ifBlank { "我" }
    val shownScale = fontScaleDraft ?: settings.fontSizeScale

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding(),
    ) {
        // 页头
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("我", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = style.textPrimary)
                Text("个性化与数据", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 个人资料卡
            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), elevation = 10.dp).padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(56.dp).background(style.accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(shownName.take(1), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(shownName, style = MaterialTheme.typography.titleLarge, color = style.textPrimary)
                        Text("你在 {{user}} 里的称呼", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                    }
                }
                Spacer(Modifier.size(12.dp))
                OutlinedTextField(
                    value = userNameDraft ?: settings.userName,
                    onValueChange = viewModel::setUserName,
                    placeholder = { Text("留空则为「用户」") },
                    label = { Text("我的昵称") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = glassFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 模型渠道
            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), elevation = 10.dp),
            ) {
                GlassRow(
                    icon = Icons.Filled.Hub,
                    title = stringResource(R.string.providers_title),
                    subtitle = "OpenAI 兼容 / Anthropic",
                    onClick = onProviderClick,
                )
            }

            // 外观
            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), elevation = 10.dp),
            ) {
                GlassRow(
                    icon = Icons.Filled.WbSunny,
                    title = "深色模式",
                    subtitle = settings.themeMode.label,
                    onClick = {
                        val next = when (settings.themeMode) {
                            ThemeMode.SYSTEM -> ThemeMode.LIGHT
                            ThemeMode.LIGHT -> ThemeMode.DARK
                            ThemeMode.DARK -> ThemeMode.SYSTEM
                        }
                        viewModel.setThemeMode(next)
                    },
                )
                GlassDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIcon(Icons.Filled.TextFields)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("字体大小", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                        Slider(
                            value = shownScale,
                            onValueChange = { viewModel.setFontSizeScale(it) },
                            valueRange = MIN_FONT_SCALE..MAX_FONT_SCALE,
                            steps = 8,
                            colors = SliderDefaults.colors(
                                thumbColor = style.accent,
                                activeTrackColor = style.accent,
                                inactiveTrackColor = style.textSecondary.copy(alpha = 0.25f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        "${(shownScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = style.textSecondary,
                    )
                }
                GlassDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIcon(Icons.Filled.Language)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("允许本地 HTTP", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                        Text("仅用于本机 Ollama 等 http:// 地址", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
                    }
                    Switch(
                        checked = settings.allowCleartextLocal,
                        onCheckedChange = { viewModel.setAllowCleartextLocal(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = style.accent,
                        ),
                    )
                }
            }

            // 数据
            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), elevation = 10.dp),
            ) {
                GlassRow(
                    icon = Icons.Filled.CloudUpload,
                    title = "导出数据",
                    subtitle = "好友、会话与消息导出为 JSON（不含 API Key）",
                    onClick = onExport,
                )
                GlassDivider()
                GlassRow(
                    icon = Icons.Filled.CloudDownload,
                    title = "导入数据",
                    subtitle = "合并导入：同 id 的好友/会话会覆盖本地同条目，其余数据保留",
                    onClick = onImport,
                )
            }

            if (!importMessage.isNullOrBlank()) {
                Text(
                    text = importMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = style.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(20.dp), elevation = 0.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            Text(
                text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME) + " · 本地优先 · 数据只保存在本机",
                style = MaterialTheme.typography.labelSmall,
                color = style.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
            Spacer(Modifier.size(GlassTabBarSpace))
        }
    }
}

@Composable
private fun GlassRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val style = LocalGlassStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
            }
        }
        if (onClick != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = style.textSecondary)
        }
    }
}

@Composable
private fun GlassIcon(icon: ImageVector) {
    val style = LocalGlassStyle.current
    Box(
        modifier = Modifier.size(36.dp).glass(CircleShape, elevation = 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = style.accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GlassDivider() {
    val style = LocalGlassStyle.current
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = style.divider,
    )
}

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalGlassStyle.current.accent,
    unfocusedBorderColor = LocalGlassStyle.current.textSecondary.copy(alpha = 0.35f),
    focusedLabelColor = LocalGlassStyle.current.accent,
    unfocusedLabelColor = LocalGlassStyle.current.textSecondary,
    cursorColor = LocalGlassStyle.current.accent,
    focusedTextColor = LocalGlassStyle.current.textPrimary,
    unfocusedTextColor = LocalGlassStyle.current.textPrimary,
)
