package com.aichat.app.ui.me

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.BuildConfig
import com.aichat.app.R
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.data.datastore.ThemeMode
import com.aichat.app.ui.theme.MAX_FONT_SCALE
import com.aichat.app.ui.theme.MIN_FONT_SCALE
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ListItem(
            headlineContent = { Text("我的昵称") },
            supportingContent = {
                OutlinedTextField(
                    value = userNameDraft ?: settings.userName,
                    onValueChange = viewModel::setUserName,
                    placeholder = { Text("用于 {{user}}，留空则为「用户」") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            },
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text(stringResource(R.string.providers_title)) },
            supportingContent = { Text("OpenAI 兼容 / Anthropic") },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onProviderClick),
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text("深色模式") },
            supportingContent = { Text(settings.themeMode.label) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            modifier = Modifier.clickable {
                val next = when (settings.themeMode) {
                    ThemeMode.SYSTEM -> ThemeMode.LIGHT
                    ThemeMode.LIGHT -> ThemeMode.DARK
                    ThemeMode.DARK -> ThemeMode.SYSTEM
                }
                viewModel.setThemeMode(next)
            },
        )
        ListItem(
            headlineContent = { Text("字体大小") },
            supportingContent = {
                val shownScale = fontScaleDraft ?: settings.fontSizeScale
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${(shownScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = shownScale,
                        onValueChange = { viewModel.setFontSizeScale(it) },
                        valueRange = MIN_FONT_SCALE..MAX_FONT_SCALE,
                        steps = 8,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
            },
        )
        ListItem(
            headlineContent = { Text("允许本地 HTTP") },
            supportingContent = { Text("仅用于本机 Ollama 等 http:// 地址") },
            trailingContent = {
                Switch(
                    checked = settings.allowCleartextLocal,
                    onCheckedChange = { viewModel.setAllowCleartextLocal(it) },
                )
            },
        )
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        ListItem(
            headlineContent = { Text("导出数据") },
            supportingContent = { Text("好友、会话与消息导出为 JSON（不含 API Key）") },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onExport),
        )
        ListItem(
            headlineContent = { Text("导入数据") },
            supportingContent = { Text("合并导入：同 id 的好友/会话会覆盖本地同条目，其余数据保留") },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onImport),
        )
        if (!importMessage.isNullOrBlank()) {
            Text(
                text = importMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(
            text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
    }
}
