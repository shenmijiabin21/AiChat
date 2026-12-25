package com.aichat.app.ui.me

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.ui.GlassTabBarSpace
import com.aichat.app.ui.components.UserAvatar
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassListRow
import com.aichat.app.ui.theme.touchGlint

@Composable
fun MeScreen(
    settings: AppSettings,
    onProviderClick: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    importMessage: String?,
    onExportJson: (() -> Unit)? = null,
    onExportEncrypted: (() -> Unit)? = null,
    importBusy: Boolean = false,
    onOpenAppearance: () -> Unit = {},
    onOpenAi: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenGlobalMemories: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val userNameDraft by viewModel.userNameDraft.collectAsState()
    val style = LocalGlassStyle.current
    val shownName = (userNameDraft ?: settings.userName).ifBlank { "用户" }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showNicknameDialog by remember { mutableStateOf(false) }

    val pickAvatar = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.pickUserAvatar(uri) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        // 顶部栏：大标题 + 设置按钮
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 18.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "我的",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = style.textPrimary,
                letterSpacing = 1.sp,
                modifier = Modifier.weight(1f),
            )
            com.aichat.app.ui.GlassIconButton(
                onClick = { showSettingsSheet = true },
                icon = Icons.Filled.Settings,
                contentDescription = "设置",
                tint = style.textPrimary,
            )
        }

        // 个人信息区
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .glass(RoundedCornerShape(26.dp), elevation = 7.dp)
                .touchGlint()
                .clickable { showNicknameDialog = true }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.glass(CircleShape, strong = true, elevation = 5.dp).padding(3.dp)) {
                UserAvatar(
                    name = shownName,
                    avatar = settings.userAvatar,
                    size = 68.dp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = shownName,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = style.textPrimary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "编辑昵称",
                        tint = style.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = "点头像换照片，点昵称编辑",
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        ) {
            MeCard(
                first = true,
                icon = Icons.Filled.AutoAwesome,
                title = "我的 AI",
                subtitle = "管理我的 AI 伙伴，创建专属角色",
                onClick = onOpenAi,
                accentTint = style.accent2,
            )
            // 模型设置
            MeCard(
                icon = Icons.Filled.Memory,
                title = "模型设置",
                subtitle = "选择与配置对话使用的 AI 模型",
                onClick = onProviderClick,
                accentTint = style.accent,
            )
            // 主题与外观
            MeCard(
                last = true,
                icon = Icons.Filled.Palette,
                title = "主题与外观",
                subtitle = "更换背景，调整玻璃效果",
                onClick = onOpenAppearance,
                accentTint = style.accent,
            )
            Spacer(Modifier.height(14.dp))
            MeCard(
                first = true,
                icon = Icons.Filled.History,
                title = "聊天记录",
                subtitle = "查看、搜索与管理历史对话",
                onClick = onOpenHistory,
                accentTint = style.accent2,
            )
            // 收藏消息
            MeCard(
                icon = Icons.Filled.Star,
                title = "收藏消息",
                subtitle = "收藏的重要回答与片段",
                onClick = onOpenFavorites,
                accentTint = Color(0xFFFFC107),
            )
            // 全局记忆
            MeCard(
                last = true,
                icon = Icons.Filled.Public,
                title = "全局记忆",
                subtitle = "所有好友共享的长期记忆",
                onClick = onOpenGlobalMemories,
                accentTint = style.success,
            )
            Spacer(Modifier.height(14.dp))
            MeCard(
                first = true, last = true,
                icon = Icons.Filled.Info,
                title = "关于应用",
                subtitle = "版本信息、使用帮助与反馈",
                onClick = onOpenAbout,
                accentTint = style.accent,
            )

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

            Spacer(Modifier.size(GlassTabBarSpace))
        }
    }

    // 昵称编辑弹窗
    if (showNicknameDialog) {
        var draft by remember(settings.userName) { mutableStateOf(settings.userName) }
        AlertDialog(
            onDismissRequest = { showNicknameDialog = false },
            containerColor = style.surfaceBottom,
            title = { Text("编辑昵称") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("留空则为「用户」") },
                    label = { Text("我的昵称") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = com.aichat.app.ui.theme.glassTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setUserName(draft)
                    showNicknameDialog = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showNicknameDialog = false }) { Text("取消") }
            },
        )
    }

    // 设置面板（深色模式 / 字号 / 本地 HTTP / 数据导入导出）
    if (showSettingsSheet) {
        AlertDialog(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = style.surfaceBottom,
            title = { Text("设置") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SettingsItem(
                        title = "深色模式",
                        subtitle = settings.themeMode.label,
                    ) {
                        val next = when (settings.themeMode) {
                            com.aichat.app.data.datastore.ThemeMode.SYSTEM -> com.aichat.app.data.datastore.ThemeMode.LIGHT
                            com.aichat.app.data.datastore.ThemeMode.LIGHT -> com.aichat.app.data.datastore.ThemeMode.DARK
                            com.aichat.app.data.datastore.ThemeMode.DARK -> com.aichat.app.data.datastore.ThemeMode.SYSTEM
                        }
                        viewModel.setThemeMode(next)
                    }
                    SettingsItem(
                        title = "字体大小",
                        subtitle = "${(settings.fontSizeScale * 100).toInt()}%  · 点击切换",
                    ) {
                        val next = when {
                            settings.fontSizeScale < 1.0f -> 1.0f
                            settings.fontSizeScale < 1.15f -> 1.15f
                            settings.fontSizeScale < 1.3f -> 1.3f
                            else -> 0.9f
                        }
                        viewModel.setFontSizeScale(next)
                    }
                    SettingsItem(
                        title = "允许本地 HTTP",
                        subtitle = if (settings.allowCleartextLocal) "已开启（仅用于本机 Ollama 等）" else "已关闭",
                    ) { viewModel.setAllowCleartextLocal(!settings.allowCleartextLocal) }
                    SettingsItem(
                        title = "导出完整备份（ZIP）",
                        subtitle = "好友、会话、消息、记忆与头像/背景图片（不含 API Key）",
                    ) {
                        showSettingsSheet = false
                        onExport()
                    }
                    onExportJson?.let { exportJson ->
                        SettingsItem(
                            title = "导出纯数据（JSON）",
                            subtitle = "仅数据不含图片，兼容旧备份格式（不含 API Key）",
                        ) {
                            showSettingsSheet = false
                            exportJson()
                        }
                    }
                    onExportEncrypted?.let { exportEncrypted ->
                        SettingsItem(
                            title = "导出加密备份（ZIP + 密码）",
                            subtitle = "用密码加密完整备份（含媒体），密码不保存；请牢记密码",
                        ) {
                            showSettingsSheet = false
                            exportEncrypted()
                        }
                    }
                    SettingsItem(
                        title = "低性能模式",
                        subtitle = if (settings.lowPerformanceMode) "已开启（减少模糊与动画）" else "已关闭",
                    ) {
                        viewModel.setLowPerformanceMode(!settings.lowPerformanceMode)
                    }
                    SettingsItem(
                        title = if (importBusy) "正在导入…" else "导入数据",
                        subtitle = "支持 ZIP 完整备份或 JSON 数据；合并导入，同 id 覆盖、其余保留",
                    ) {
                        if (importBusy) return@SettingsItem
                        showSettingsSheet = false
                        onImport()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettingsSheet = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun MeCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    accentTint: Color,
    first: Boolean = false,
    last: Boolean = false,
) {
    val style = LocalGlassStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassListRow(first, last)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(accentTint.copy(alpha = 0.28f), accentTint.copy(alpha = 0.14f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = accentTint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = style.textSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = style.textSecondary.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val style = LocalGlassStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = style.textPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = style.textSecondary)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = style.textSecondary,
        )
    }
}
