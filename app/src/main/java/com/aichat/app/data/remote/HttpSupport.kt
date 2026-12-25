package com.aichat.app.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume

internal val JsonLenient = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }
internal val JsonMediaType = "application/json; charset=utf-8".toMediaType()

internal fun String.ensureTrailingSlash(): String = if (endsWith("/")) this else "$this/"

internal fun String.trimBase(): String = trimEnd('/')

/**
 * 网关常把可选字段显式发成 null（如 `"usage": null`），而 `jsonObject` / `jsonArray` 是强转，
 * 遇到 JsonNull 会抛 ClassCastException 并让整条流失败，所以解析响应时一律用这两个安全转换。
 */
internal fun JsonElement?.objectOrNull(): JsonObject? = this as? JsonObject

internal fun JsonElement?.arrayOrNull(): JsonArray? = this as? JsonArray

/** 从错误响应体中尽量抽出可读的错误信息，兼容 OpenAI 与 Anthropic 的错误结构。 */
internal fun extractErrorMessage(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return runCatching {
        val obj = JsonLenient.parseToJsonElement(body).jsonObject
        val error = obj["error"] as? JsonObject
        when {
            error != null -> (error["message"] as? JsonPrimitive)?.contentOrNull
                ?: error["type"]?.jsonPrimitive?.contentOrNull
                ?: body.take(300)
            else -> (obj["message"] as? JsonPrimitive)?.contentOrNull ?: body.take(300)
        }
    }.getOrElse { body.take(300) }
}

/** 把网络异常映射成可读中文；CancellationException 原样抛出，保证协程取消语义。 */
internal fun mapNetworkError(e: Exception): String = when (e) {
    is java.net.UnknownHostException -> "无法解析主机名，请检查网络或 Base URL"
    is java.net.ConnectException -> "无法连接服务器，请检查 Base URL 和网络"
    is java.net.SocketTimeoutException -> "请求超时"
    is javax.net.ssl.SSLException -> "TLS/SSL 握手失败"
    is IOException -> "网络错误：${e.message ?: e.javaClass.simpleName}"
    else -> e.message ?: e.javaClass.simpleName
}

/**
 * 以可取消的方式等待 OkHttp 响应：协程取消时立即 [Call.cancel]，
 * 从而关闭底层连接/打断 SSE 读取，而不是等读超时。
 */
internal suspend fun Call.awaitResult(): RemoteResult<Response> = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isCancelled) return
            cont.resume(RemoteResult.Failure(null, mapNetworkError(e)))
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isCancelled) {
                response.close()
                return
            }
            if (response.isSuccessful) {
                cont.resume(RemoteResult.Success(response))
            } else {
                val body = runCatching { response.body.string() }.getOrNull()
                response.close()
                cont.resume(RemoteResult.Failure(response.code, extractErrorMessage(body) ?: "HTTP ${response.code}"))
            }
        }
    })
}

/** OkHttp 调用封装：把 non-2xx 与网络异常统一整理为 RemoteResult；取消时终止底层 Call。 */
internal suspend fun OkHttpClient.executeChecked(
    build: () -> Request,
): RemoteResult<Response> = try {
    newCall(build()).awaitResult()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    RemoteResult.Failure(null, mapNetworkError(e))
}
