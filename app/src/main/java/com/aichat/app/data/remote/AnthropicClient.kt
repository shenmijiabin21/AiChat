package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ContentPart
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

interface AnthropicApi {
    fun streamChat(provider: ProviderRuntime, request: ChatRequest): Flow<StreamEvent>
    suspend fun listModels(provider: ProviderRuntime): RemoteResult<List<String>>
    suspend fun testConnection(provider: ProviderRuntime): RemoteResult<List<String>>
}

/**
 * Anthropic Messages API：POST {base}/v1/messages。system 为独立字段，
 * user/assistant 必须严格交替，因此这里会合并相邻同角色消息并在必要时补齐首条 user。
 */
@Singleton
class AnthropicClient @Inject constructor(
    private val httpClient: OkHttpClient,
) : AnthropicApi {

    override fun streamChat(provider: ProviderRuntime, request: ChatRequest): Flow<StreamEvent> = flow {
        val body = buildBody(request)
        val host = provider.baseUrl.toHttpUrlOrNullHost()
        val httpRequest = Request.Builder()
            .url(apiBase(provider) + "/messages")
            .header("x-api-key", provider.apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("content-type", "application/json")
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
                    if (!request.stream) {
                        val raw = response.use { it.body.string() }
                        emitNonStream(raw)
                        return@flow
                    }
                    var inputTokens = 0
                    response.use { resp ->
                        SseParser.stream(resp).collect { event ->
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val root = runCatching {
                                JsonLenient.parseToJsonElement(event.data).jsonObject
                            }.getOrNull() ?: return@collect

                            when (root["type"]?.jsonPrimitive?.contentOrNull) {
                                "message_start" -> {
                                    root["message"].objectOrNull()?.get("usage").objectOrNull()
                                        ?.get("input_tokens")?.jsonPrimitive?.intOrNull
                                        ?.let { inputTokens = it }
                                }
                                "content_block_delta" -> {
                                    val delta = root["delta"].objectOrNull() ?: return@collect
                                    when (delta["type"]?.jsonPrimitive?.contentOrNull) {
                                        "text_delta" -> delta["text"]?.jsonPrimitive?.contentOrNull
                                            ?.let { emit(StreamEvent.ContentDelta(it)) }
                                        "thinking_delta" -> delta["thinking"]?.jsonPrimitive?.contentOrNull
                                            ?.let { emit(StreamEvent.ReasoningDelta(it)) }
                                    }
                                }
                                "message_delta" -> {
                                    val stopReason = root["delta"].objectOrNull()
                                        ?.get("stop_reason")?.let { it as? JsonPrimitive }?.contentOrNull
                                    val outputTokens = root["usage"].objectOrNull()
                                        ?.get("output_tokens")?.jsonPrimitive?.intOrNull
                                    if (outputTokens != null) emit(StreamEvent.Usage(inputTokens, outputTokens))
                                    if (stopReason != null) emit(StreamEvent.Done(stopReason))
                                }
                                "message_stop" -> emit(StreamEvent.Done(null))
                                "error" -> {
                                    val error = root["error"].objectOrNull()
                                    val message = error?.get("message")?.jsonPrimitive?.contentOrNull ?: "模型返回错误"
                                    val code = error?.get("code")?.let { it as? JsonPrimitive }?.contentOrNull?.toIntOrNull()
                                    emit(StreamEvent.Failed(code, message))
                                }
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emit(StreamEvent.Failed(null, mapNetworkError(e)))
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun kotlinx.coroutines.flow.FlowCollector<StreamEvent>.emitNonStream(raw: String) {
        val root = runCatching { JsonLenient.parseToJsonElement(raw).jsonObject }.getOrNull()
        if (root == null) {
            emit(StreamEvent.Failed(null, "无法解析响应"))
            return
        }
        root["content"].arrayOrNull()?.forEach { block ->
            val obj = block as? JsonObject ?: return@forEach
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "text" -> obj["text"]?.jsonPrimitive?.contentOrNull?.let { emit(StreamEvent.ContentDelta(it)) }
                "thinking" -> obj["thinking"]?.jsonPrimitive?.contentOrNull?.let { emit(StreamEvent.ReasoningDelta(it)) }
            }
        }
        val usage = root["usage"].objectOrNull()
        val input = usage?.get("input_tokens")?.jsonPrimitive?.intOrNull
        val output = usage?.get("output_tokens")?.jsonPrimitive?.intOrNull
        if (input != null && output != null) emit(StreamEvent.Usage(input, output))
        emit(StreamEvent.Done(root["stop_reason"]?.let { it as? JsonPrimitive }?.contentOrNull))
    }

    override suspend fun listModels(provider: ProviderRuntime): RemoteResult<List<String>> = fetchModels(provider)

    override suspend fun testConnection(provider: ProviderRuntime): RemoteResult<List<String>> = fetchModels(provider)

    private suspend fun fetchModels(provider: ProviderRuntime): RemoteResult<List<String>> {
        val host = provider.baseUrl.toHttpUrlOrNullHost()
        val request = Request.Builder()
            .url(apiBase(provider) + "/models?limit=1000")
            .header("x-api-key", provider.apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .get()
            .cleartextPolicy(host, provider.allowCleartext)
            .build()
        // 阻塞的 OkHttp 调用与响应体读取都放到 IO 线程：测试连接从 viewModelScope（主线程）调用。
        return withContext(Dispatchers.IO) {
            when (val result = httpClient.executeChecked { request }) {
                is RemoteResult.Failure -> result
                is RemoteResult.Success -> {
                    val raw = result.value.use { it.body.string() }
                    val parsed = runCatching {
                        val root = JsonLenient.parseToJsonElement(raw).jsonObject
                        val data = root["data"].arrayOrNull() ?: JsonArray(emptyList())
                        data.mapNotNull { it.objectOrNull()?.get("id")?.jsonPrimitive?.contentOrNull }.sorted()
                    }.getOrElse { emptyList() }
                    RemoteResult.Success(parsed)
                }
            }
        }
    }

    private fun buildBody(request: ChatRequest): JsonObject {
        val systemParts = mutableListOf<String>()
        val rawMessages = mutableListOf<Pair<String, ChatMessage>>()
        request.messages.forEach { message ->
            if (message.role == ChatRole.SYSTEM) {
                systemParts += message.text
            } else {
                val role = if (message.role == ChatRole.USER) "user" else "assistant"
                rawMessages += role to message
            }
        }
        // 合并相邻同角色消息，保证严格交替。
        val merged = mutableListOf<Pair<String, ChatMessage>>()
        rawMessages.forEach { (role, msg) ->
            if (merged.isNotEmpty() && merged.last().first == role) {
                val (prevRole, prevMsg) = merged.removeAt(merged.lastIndex)
                merged += prevRole to mergeMessages(prevMsg, msg)
            } else {
                merged += role to msg
            }
        }
        // Anthropic 要求第一条必须是 user；正常对话历史总以 user 开头，这里只兜底。
        if (merged.isEmpty() || merged.first().first != "user") {
            merged.add(0, "user" to ChatMessage.text(ChatRole.USER, "..."))
        }
        return buildJsonObject {
            put("model", request.model)
            put("max_tokens", request.maxTokens ?: DEFAULT_MAX_TOKENS)
            put("stream", request.stream)
            val system = systemParts.joinToString("\n\n").trim()
            if (system.isNotEmpty()) put("system", system)
            request.temperature?.let { put("temperature", it) }
            request.topP?.let { put("top_p", it) }
            putJsonArray("messages") {
                merged.forEach { (role, message) -> add(toAnthropicMessage(role, message)) }
            }
        }
    }

    private fun mergeMessages(a: ChatMessage, b: ChatMessage): ChatMessage {
        val first = a.parts.firstOrNull()
        val second = b.parts.firstOrNull()
        // 两侧都是纯文本时保留原有的单字符串编码，避免把普通历史变成内容块数组。
        if (first is ContentPart.Text && a.parts.size == 1 && second is ContentPart.Text && b.parts.size == 1) {
            return ChatMessage.text(a.role, first.text + "\n\n" + second.text)
        }
        return ChatMessage(a.role, a.parts + listOf(ContentPart.Text("\n\n")) + b.parts)
    }

    private fun toAnthropicMessage(role: String, message: ChatMessage): JsonObject = buildJsonObject {
        put("role", role)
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
                            put("type", "image")
                            putJsonObject("source") {
                                put("type", "base64")
                                put("media_type", part.mimeType)
                                put("data", part.base64)
                            }
                        })
                    }
                }
            }
        }
    }

    private fun apiBase(provider: ProviderRuntime): String {
        val base = provider.baseUrl.trimBase()
        return if (base.endsWith("/v1")) base else "$base/v1"
    }

    companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
        const val DEFAULT_MAX_TOKENS = 4096
    }
}
