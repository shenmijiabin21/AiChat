package com.aichat.app.ui.providers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.remote.RemoteResult
import com.aichat.app.data.repository.ProviderRepository
import com.aichat.app.domain.model.ProviderTestResult
import com.aichat.app.domain.model.ProviderType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProviderEditUiState(
    val isNew: Boolean = true,
    val providerId: String? = null,
    val type: ProviderType = ProviderType.OPENAI_COMPAT,
    val name: String = "",
    val baseUrl: String = ProviderType.OPENAI_COMPAT.defaultBaseUrl,
    val apiKey: String = "",
    val hasSavedKey: Boolean = false,
    val modelIds: List<String> = emptyList(),
    val defaultModel: String? = null,
    val allowCleartext: Boolean = false,
    /** 当前选中模型的能力配置；未配置时为 null。 */
    val modelConfig: com.aichat.app.domain.model.ModelConfig? = null,
    val contextWindowText: String = "",
    val maxOutputTokensText: String = "",
    val supportsVision: Boolean? = null,
    val supportsReasoning: Boolean? = null,
    val supportsStreaming: Boolean? = null,
    val isLoading: Boolean = false,
    val isTesting: Boolean = false,
    val isFetchingModels: Boolean = false,
    /** 仅用于界面展示；任何情况下 API Key 都不会回显已保存的内容。 */
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val saved: Boolean = false,
)

@HiltViewModel
class ProviderEditViewModel @Inject constructor(
    private val repository: ProviderRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val providerId: String? = savedStateHandle.get<String>("id")?.takeIf { it.isNotBlank() && it != "null" }

    private val _state = MutableStateFlow(ProviderEditUiState())
    val state: StateFlow<ProviderEditUiState> = _state.asStateFlow()

    init {
        if (providerId != null) load(providerId)
    }

    private fun load(id: String) = viewModelScope.launch {
        _state.update { it.copy(isLoading = true) }
        val config = repository.get(id)
        if (config == null) {
            _state.update { it.copy(isLoading = false, errorMessage = "渠道不存在") }
            return@launch
        }
        _state.update {
            it.copy(
                isNew = false,
                providerId = id,
                type = config.type,
                name = config.name,
                baseUrl = config.baseUrl,
                hasSavedKey = repository.hasApiKey(id),
                modelIds = config.modelIds,
                defaultModel = config.defaultModel,
                allowCleartext = config.allowCleartext,
                isLoading = false,
            )
        }
        loadModelConfig(config.defaultModel)
    }

    private fun loadModelConfig(model: String?) = viewModelScope.launch {
        val s = _state.value
        val providerId = s.providerId ?: return@launch
        if (model.isNullOrBlank()) {
            _state.update { it.copy(modelConfig = null, contextWindowText = "", maxOutputTokensText = "", supportsVision = null, supportsReasoning = null, supportsStreaming = null) }
            return@launch
        }
        val cfg = repository.modelConfig(providerId, model)
        _state.update {
            it.copy(
                modelConfig = cfg,
                contextWindowText = cfg?.contextWindow?.toString().orEmpty(),
                maxOutputTokensText = cfg?.maxOutputTokens?.toString().orEmpty(),
                supportsVision = cfg?.supportsVision,
                supportsReasoning = cfg?.supportsReasoning,
                supportsStreaming = cfg?.supportsStreaming,
            )
        }
    }

    fun onTypeChange(type: ProviderType) {
        _state.update { s ->
            s.copy(
                type = type,
                baseUrl = if (s.isNew && s.baseUrl == s.type.defaultBaseUrl) type.defaultBaseUrl else s.baseUrl,
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    fun onNameChange(value: String) = _state.update { it.copy(name = value) }
    fun onBaseUrlChange(value: String) = _state.update { it.copy(baseUrl = value) }
    fun onApiKeyChange(value: String) = _state.update { it.copy(apiKey = value.trim()) }
    fun onDefaultModelChange(value: String?) {
        _state.update { it.copy(defaultModel = value) }
        loadModelConfig(value)
    }
    fun onAllowCleartextChange(value: Boolean) = _state.update { it.copy(allowCleartext = value) }
    fun onContextWindowChange(value: String) = _state.update { it.copy(contextWindowText = value.filter { c -> c.isDigit() }) }
    fun onMaxOutputTokensChange(value: String) = _state.update { it.copy(maxOutputTokensText = value.filter { c -> c.isDigit() }) }
    fun onSupportsVisionChange(value: Boolean?) = _state.update { it.copy(supportsVision = value) }
    fun onSupportsReasoningChange(value: Boolean?) = _state.update { it.copy(supportsReasoning = value) }
    fun onSupportsStreamingChange(value: Boolean?) = _state.update { it.copy(supportsStreaming = value) }
    fun clearStatus() = _state.update { it.copy(statusMessage = null, errorMessage = null) }

    fun test() = viewModelScope.launch {
        val s = _state.value
        _state.update { it.copy(isTesting = true, statusMessage = null, errorMessage = null) }
        val result = repository.testConnection(
            type = s.type,
            baseUrl = s.baseUrl,
            apiKey = s.apiKey.takeIf { it.isNotBlank() },
            existingId = s.providerId,
            allowCleartext = s.allowCleartext,
        )
        _state.update { cur ->
            when (result) {
                is ProviderTestResult.Success -> cur.copy(
                    isTesting = false,
                    statusMessage = "连接成功，可用模型 ${result.models.size} 个",
                    modelIds = result.models,
                    defaultModel = cur.defaultModel?.takeIf { m -> result.models.contains(m) } ?: result.models.firstOrNull(),
                )
                is ProviderTestResult.Failure -> cur.copy(isTesting = false, errorMessage = result.message)
            }
        }
    }

    fun fetchModels() = viewModelScope.launch {
        val s = _state.value
        if (s.providerId == null) {
            _state.update { it.copy(errorMessage = "请先保存渠道再拉取模型") }
            return@launch
        }
        _state.update { it.copy(isFetchingModels = true, statusMessage = null, errorMessage = null) }
        when (val r = repository.fetchModels(s.providerId)) {
            is RemoteResult.Success -> _state.update {
                it.copy(
                    isFetchingModels = false,
                    modelIds = r.value,
                    defaultModel = it.defaultModel?.takeIf { m -> r.value.contains(m) } ?: r.value.firstOrNull(),
                    statusMessage = "已拉取 ${r.value.size} 个模型",
                )
            }
            is RemoteResult.Failure -> _state.update {
                it.copy(isFetchingModels = false, errorMessage = r.message)
            }
        }
    }

    fun save() {
        val s = _state.value
        if (s.name.isBlank()) {
            _state.update { it.copy(errorMessage = "请填写名称") }
            return
        }
        if (s.baseUrl.isBlank()) {
            _state.update { it.copy(errorMessage = "请填写 Base URL") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val saved = repository.save(
                id = s.providerId,
                type = s.type,
                name = s.name,
                baseUrl = s.baseUrl,
                apiKey = if (s.isNew || s.apiKey.isNotBlank()) s.apiKey else null,
                modelIds = s.modelIds,
                defaultModel = s.defaultModel,
                allowCleartext = s.allowCleartext,
            )
            // 保存当前默认模型的能力配置（仅当用户填了或选了任一能力项时写入）。
            val model = s.defaultModel?.takeIf { it.isNotBlank() }
            if (model != null && (s.contextWindowText.isNotBlank() || s.maxOutputTokensText.isNotBlank() ||
                    s.supportsVision != null || s.supportsReasoning != null || s.supportsStreaming != null)
            ) {
                repository.saveModelConfig(
                    com.aichat.app.domain.model.ModelConfig(
                        providerId = saved.id,
                        modelId = model,
                        contextWindow = s.contextWindowText.toIntOrNull(),
                        maxOutputTokens = s.maxOutputTokensText.toIntOrNull(),
                        supportsVision = s.supportsVision,
                        supportsReasoning = s.supportsReasoning,
                        supportsStreaming = s.supportsStreaming,
                    )
                )
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    providerId = saved.id,
                    isNew = false,
                    hasSavedKey = repository.hasApiKey(saved.id),
                    apiKey = "",
                    saved = true,
                )
            }
        }
    }
}
