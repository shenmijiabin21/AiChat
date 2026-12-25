package com.aichat.app.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * 按请求拦截明文 HTTP：
 * - 默认只允许 HTTPS；
 * - 渠道 Base URL 显式开启「允许明文 HTTP」时，仅放行该渠道自己的主机（[CleartextPolicy]）；
 * - 用户开启「允许本地 HTTP」时，放行 localhost / 回环 / 局域网地址（本机 Ollama 等）。
 * 作为 network interceptor 安装，因此重定向后的每一次实际请求都会再次校验。
 */
class CleartextGuard : Interceptor {
    @Volatile
    private var allowLocal: Boolean = false

    fun setAllowCleartextLocal(allow: Boolean) {
        allowLocal = allow
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (url.scheme == "http") {
            val policy = request.tag(CleartextPolicy::class.java)
            val allowedByProvider = policy != null && policy.allow && policy.host == url.host
            val allowedByLocal = allowLocal && LocalHosts.isLocal(url.host)
            if (!allowedByProvider && !allowedByLocal) {
                throw IOException("已禁止明文 HTTP 请求：请先为该渠道开启「允许明文 HTTP」或开启「允许本地 HTTP」")
            }
        }
        return chain.proceed(request)
    }
}
