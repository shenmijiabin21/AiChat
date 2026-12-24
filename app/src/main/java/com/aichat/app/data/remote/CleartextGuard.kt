package com.aichat.app.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * 按用户设置拦截明文 HTTP 请求：默认仅允许 HTTPS，只有「允许本地 HTTP」开关打开时才放行 http://。
 * OkHttp 拦截器是同步的，开关由 [setAllowCleartext] 在收集设置时更新（volatile）。
 */
class CleartextGuard : Interceptor {
    @Volatile
    private var allowCleartext: Boolean = false

    fun setAllowCleartext(allow: Boolean) {
        allowCleartext = allow
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!allowCleartext && request.url.scheme == "http") {
            throw IOException("已禁止明文 HTTP 请求：请在「我 → 允许本地 HTTP」中开启后再试")
        }
        return chain.proceed(request)
    }
}
