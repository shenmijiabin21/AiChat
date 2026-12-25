package com.aichat.app.domain.model

enum class ProviderType(val label: String, val defaultBaseUrl: String) {
    OPENAI_COMPAT("OpenAI 兼容", "https://api.openai.com/v1"),
    ANTHROPIC("Anthropic", "https://api.anthropic.com"),
}

data class ProviderConfig(
    val id: String,
    val type: ProviderType,
    val name: String,
    val baseUrl: String,
    val modelIds: List<String> = emptyList(),
    val defaultModel: String? = null,
    val isEnabled: Boolean = true,
    /** 是否显式允许该渠道使用明文 HTTP（仅放行其 Base URL 主机）。 */
    val allowCleartext: Boolean = false,
)

sealed interface ProviderTestResult {
    data class Success(val models: List<String>) : ProviderTestResult
    data class Failure(val message: String) : ProviderTestResult
}
