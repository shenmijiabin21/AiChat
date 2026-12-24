package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ProviderType
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** 按渠道类型把请求分发给具体客户端。 */
interface LlmGateway {
    fun streamChat(provider: ProviderRuntime, request: ChatRequest): Flow<StreamEvent>
    suspend fun listModels(provider: ProviderRuntime): RemoteResult<List<String>>
    suspend fun testConnection(provider: ProviderRuntime): RemoteResult<List<String>>
}

@Singleton
class DefaultLlmGateway @Inject constructor(
    private val openAiCompatApi: OpenAiCompatApi,
    private val anthropicApi: AnthropicApi,
) : LlmGateway {

    override fun streamChat(provider: ProviderRuntime, request: ChatRequest): Flow<StreamEvent> =
        when (provider.type) {
            ProviderType.OPENAI_COMPAT -> openAiCompatApi.streamChat(provider, request)
            ProviderType.ANTHROPIC -> anthropicApi.streamChat(provider, request)
        }

    override suspend fun listModels(provider: ProviderRuntime): RemoteResult<List<String>> =
        when (provider.type) {
            ProviderType.OPENAI_COMPAT -> openAiCompatApi.listModels(provider)
            ProviderType.ANTHROPIC -> anthropicApi.listModels(provider)
        }

    override suspend fun testConnection(provider: ProviderRuntime): RemoteResult<List<String>> =
        when (provider.type) {
            ProviderType.OPENAI_COMPAT -> openAiCompatApi.testConnection(provider)
            ProviderType.ANTHROPIC -> anthropicApi.testConnection(provider)
        }
}
