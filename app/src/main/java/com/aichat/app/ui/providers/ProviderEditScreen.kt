package com.aichat.app.ui.providers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aichat.app.R
import com.aichat.app.ui.theme.glassTextFieldColors
import com.aichat.app.domain.model.ProviderType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderEditScreen(
    providerId: String?,
    onBack: () -> Unit,
    viewModel: ProviderEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var modelPickerOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        com.aichat.app.ui.components.GlassNavBar(
            title = stringResource(if (state.isNew) R.string.provider_add else R.string.provider_edit),
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
                item {
                    Text(stringResource(R.string.provider_type), style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ProviderType.entries.forEach { type ->
                            FilterChip(
                                selected = state.type == type,
                                onClick = { viewModel.onTypeChange(type) },
                                label = { Text(type.label) },
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = viewModel::onNameChange,
                        label = { Text(stringResource(R.string.provider_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
                    OutlinedTextField(
                        value = state.baseUrl,
                        onValueChange = viewModel::onBaseUrlChange,
                        label = { Text(stringResource(R.string.provider_base_url)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
                    val httpWarning = state.baseUrl.trim().startsWith("http://", ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("允许此渠道使用明文 HTTP", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = if (httpWarning) {
                                    "Base URL 为 http://，开启后将明文传输请求与 API Key（仅放行该主机）"
                                } else {
                                    "默认只允许 HTTPS；仅当渠道确实不支持 HTTPS 时开启"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (httpWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = state.allowCleartext,
                            onCheckedChange = viewModel::onAllowCleartextChange,
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        value = state.apiKey,
                        onValueChange = viewModel::onApiKeyChange,
                        label = { Text(stringResource(R.string.provider_api_key)) },
                        placeholder = {
                            if (state.hasSavedKey) Text("已保存，留空则保持不变")
                        },
                        supportingText = {
                            if (state.hasSavedKey) Text(stringResource(R.string.provider_api_key_keep_hint))
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(),
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::test,
                            enabled = !state.isTesting,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.isTesting) {
                                CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.height(0.dp))
                            } else {
                                Text(stringResource(R.string.provider_test))
                            }
                        }
                        OutlinedButton(
                            onClick = viewModel::fetchModels,
                            enabled = !state.isFetchingModels && state.providerId != null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("拉取模型")
                        }
                    }
                }
                state.statusMessage?.let { message ->
                    item {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                state.errorMessage?.let { message ->
                    item {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                item {
                    Text(stringResource(R.string.provider_default_model), style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.defaultModel ?: "未选择",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { modelPickerOpen = !modelPickerOpen },
                            enabled = state.modelIds.isNotEmpty(),
                        ) { Text("选择") }
                    }
                }
                if (modelPickerOpen) {
                    items(state.modelIds, key = { it }) { model ->
                        FilterChip(
                            selected = state.defaultModel == model,
                            onClick = {
                                viewModel.onDefaultModelChange(model)
                                modelPickerOpen = false
                            },
                            label = { Text(model) },
                        )
                    }
                }
                item {
                    Text("默认模型能力（可选，留空按保守上限估算）", style = MaterialTheme.typography.labelLarge)
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.contextWindowText,
                            onValueChange = viewModel::onContextWindowChange,
                            label = { Text("上下文窗口") },
                            placeholder = { Text("如 128000") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            colors = glassTextFieldColors(),
                        )
                        OutlinedTextField(
                            value = state.maxOutputTokensText,
                            onValueChange = viewModel::onMaxOutputTokensChange,
                            label = { Text("最大输出") },
                            placeholder = { Text("如 8192") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            colors = glassTextFieldColors(),
                        )
                    }
                }
                item {
                    CapabilityRow(
                        label = "支持图片输入",
                        value = state.supportsVision,
                        onChange = viewModel::onSupportsVisionChange,
                    )
                }
                item {
                    CapabilityRow(
                        label = "支持推理/思考",
                        value = state.supportsReasoning,
                        onChange = viewModel::onSupportsReasoningChange,
                    )
                }
                item {
                    CapabilityRow(
                        label = "支持流式输出",
                        value = state.supportsStreaming,
                        onChange = viewModel::onSupportsStreamingChange,
                    )
                }
        }
        Button(
            onClick = viewModel::save,
            enabled = !state.isLoading,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.provider_save))
            }
        }
    }

    if (state.saved) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
    }
}

/** 三态能力开关：未知（null）/ 支持（true）/ 不支持（false），未知不承诺支持。 */
@Composable
private fun CapabilityRow(
    label: String,
    value: Boolean?,
    onChange: (Boolean?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = value == null, onClick = { onChange(null) }, label = { Text("未知") })
            FilterChip(selected = value == true, onClick = { onChange(true) }, label = { Text("支持") })
            FilterChip(selected = value == false, onClick = { onChange(false) }, label = { Text("不支持") })
        }
    }
}
