package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ProviderType
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.flow.Flow

interface LlmClient {
    val type: ProviderType
    fun stream(request: ChatRequest): Flow<StreamEvent>
}

sealed interface RemoteResult<out T> {
    data class Success<T>(val value: T) : RemoteResult<T>
    data class Failure(val code: Int?, val message: String) : RemoteResult<Nothing>
}

/** 运行期可变的渠道参数；baseUrl 由用户配置，apiKey 从加密存储取出后只存在于内存。 */
data class ProviderRuntime(
    val type: ProviderType,
    val baseUrl: String,
    val apiKey: String,
    val defaultHeaders: Map<String, String> = emptyMap(),
    /** 该渠道是否显式允许明文 HTTP；只放行该渠道 Base URL 的主机。 */
    val allowCleartext: Boolean = false,
)
