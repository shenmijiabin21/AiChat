package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ContentPart
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

interface OpenAiCompatApi {
    fun streamChat(provider: ProviderRuntime, request: ChatRequest): Flow<StreamEvent>
    suspend fun listModels(provider: ProviderRuntime): RemoteResult<List<String>>
    suspend fun testConnection(provider: ProviderRuntime): RemoteResult<List<String>>
}

/**
 * OpenAI 兼容渠道：POST {baseUrl}/chat/completions (stream) 与 GET {baseUrl}/models。
 * baseUrl 约定形如 `https://api.example.com/v1`（含 /v1），与 OpenAI SDK 习惯一致。
 */
@Singleton
class OpenAiCompatClient @Inject constructor(
    private val httpClient: OkHttpClient,
) : OpenAiCompatApi {

    override fun streamChat(provider: ProviderRuntime, request: ChatRequest): Flow<StreamEvent> = flow {
        val body = buildChatBody(request)
        val host = provider.baseUrl.toHttpUrlOrNullHost()
        val httpRequest = Request.Builder()
            .url(provider.baseUrl.trimBase() + "/chat/completions")
            .header("Authorization", "Bearer ${provider.apiKey}")
            .header("Accept", "text/event-stream")
            .post(body.toString().toRequestBody(JsonMediaType))
            .cleartextPolicy(host, provider.allowCleartext)
            .build()

        when (val result = httpClient.executeChecked { httpRequest }) {
            is RemoteResult.Failure -> {
                emit(StreamEvent.Failed(result.code, result.message))
                return@flow
            }
            is RemoteResult.Success -> {
                val response = result.value
                try {
                    val contentType = response.header("Content-Type").orEmpty()
                    if (!contentType.contains("text/event-stream") && !request.stream) {
                        // 非流式 JSON 响应的兜底（部分代理不支持 stream）
                        val raw = response.use { it.body.string() }
                        emitAllNonStream(raw)
                    } else {
                        response.use { resp ->
                            SseParser.stream(resp).collect { event ->
                                currentCoroutineContext().ensureActive()
                                if (event.data == "[DONE]") {
                                    emit(StreamEvent.Done(null))
                                    return@collect
                                }
                                emitEvent(event.data)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emit(StreamEvent.Failed(null, mapNetworkError(e)))
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun FlowCollector<StreamEvent>.emitAllNonStream(raw: String) {
        val root = runCatching { JsonLenient.parseToJsonElement(raw).jsonObject }.getOrNull()
        val choice = root?.get("choices").arrayOrNull()?.firstOrNull().objectOrNull()
        val message = choice?.get("message").objectOrNull()
        val content = message?.get("content")?.jsonPrimitive?.contentOrNull
        if (content != null) emit(StreamEvent.ContentDelta(content))
        val reasoning = message?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
            ?: message?.get("reasoning")?.jsonPrimitive?.contentOrNull
        if (reasoning != null) emit(StreamEvent.ReasoningDelta(reasoning))
        val usage = root?.get("usage").objectOrNull()
        if (usage != null) {
            val prompt = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull
            val completion = usage["completion_tokens"]?.jsonPrimitive?.intOrNull
            if (prompt != null && completion != null) emit(StreamEvent.Usage(prompt, completion))
        }
        emit(StreamEvent.Done(choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull))
    }

    private suspend fun FlowCollector<StreamEvent>.emitEvent(data: String) {
        if (data.isBlank()) return
        val root = runCatching { JsonLenient.parseToJsonElement(data).jsonObject }.getOrNull() ?: return
        val error = root["error"] as? JsonObject
        if (error != null) {
            val message = error["message"]?.jsonPrimitive?.contentOrNull ?: "模型返回错误"
            val code = error["code"]?.let { it as? JsonPrimitive }?.contentOrNull?.toIntOrNull()
            emit(StreamEvent.Failed(code, message))
            return
        }
        // 最后一个分片可能用空 choices 携带 usage，所以 choices 缺失时不能直接返回。
        val choice = root["choices"].arrayOrNull()?.firstOrNull().objectOrNull()
        val delta = choice?.get("delta").objectOrNull()
        val content = delta?.get("content")?.jsonPrimitive?.contentOrNull
        if (!content.isNullOrEmpty()) emit(StreamEvent.ContentDelta(content))
        val reasoning = delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
            ?: delta?.get("reasoning")?.jsonPrimitive?.contentOrNull
        if (!reasoning.isNullOrEmpty()) emit(StreamEvent.ReasoningDelta(reasoning))
        val usage = root["usage"].objectOrNull()
        if (usage != null) {
            val prompt = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull
            val completion = usage["completion_tokens"]?.jsonPrimitive?.intOrNull
            if (prompt != null && completion != null) emit(StreamEvent.Usage(prompt, completion))
        }
        val finishReason = choice?.get("finish_reason")?.let { it as? JsonPrimitive }?.contentOrNull
        if (finishReason != null) emit(StreamEvent.Done(finishReason))
    }

    override suspend fun listModels(provider: ProviderRuntime): RemoteResult<List<String>> =
        fetchModels(provider)

    override suspend fun testConnection(provider: ProviderRuntime): RemoteResult<List<String>> =
        fetchModels(provider)

    private suspend fun fetchModels(provider: ProviderRuntime): RemoteResult<List<String>> {
        val host = provider.baseUrl.toHttpUrlOrNullHost()
        val request = Request.Builder()
            .url(provider.baseUrl.trimBase() + "/models")
            .header("Authorization", "Bearer ${provider.apiKey}")
            .get()
            .cleartextPolicy(host, provider.allowCleartext)
            .build()
        // 阻塞的 OkHttp 调用与响应体读取都放到 IO 线程：测试连接从 viewModelScope（主线程）调用。
        return withContext(Dispatchers.IO) {
            when (val result = httpClient.executeChecked { request }) {
                is RemoteResult.Failure -> result
                is RemoteResult.Success -> {
                    val response = result.value
                    val raw = response.use { it.body.string() }
                    val parsed = runCatching {
                        val root = JsonLenient.parseToJsonElement(raw).jsonObject
                        val data = root["data"].arrayOrNull() ?: JsonArray(emptyList())
                        data.mapNotNull { it.objectOrNull()?.get("id")?.jsonPrimitive?.contentOrNull }
                            .sorted()
                    }.getOrElse { emptyList() }
                    RemoteResult.Success(parsed)
                }
            }
        }
    }

    private fun buildChatBody(request: ChatRequest): JsonObject = buildJsonObject {
        put("model", request.model)
        put("stream", request.stream)
        request.temperature?.let { put("temperature", it) }
        request.topP?.let { put("top_p", it) }
        request.maxTokens?.let { put("max_tokens", it) }
        putJsonArray("messages") {
            request.messages.forEach { add(toOpenAiMessage(it)) }
        }
    }

    private fun toOpenAiMessage(message: ChatMessage): JsonObject = buildJsonObject {
        put("role", message.role.name.lowercase())
        if (!message.hasImage) {
            put("content", message.text)
        } else {
            putJsonArray("content") {
                message.parts.forEach { part ->
                    when (part) {
                        is ContentPart.Text -> add(buildJsonObject {
                            put("type", "text")
                            put("text", part.text)
                        })
                        is ContentPart.Image -> add(buildJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:${part.mimeType};base64,${part.base64}")
                            }
                        })
                    }
                }
            }
        }
    }
}

/** 从 Base URL 中取出主机名；解析失败返回空串（此时明文策略不会匹配，安全默认拒绝）。 */
internal fun String.toHttpUrlOrNullHost(): String =
    runCatching { toHttpUrl().host }.getOrDefault("")
