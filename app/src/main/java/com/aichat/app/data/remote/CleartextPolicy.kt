package com.aichat.app.data.remote

import okhttp3.Request
import java.net.InetAddress

/**
 * 随请求携带的明文授权信息：只有渠道显式开启「允许明文 HTTP」时才会附带，
 * 且仅对 [host] 这一个主机生效（重定向到其它主机的 http 仍会被拒绝）。
 */
data class CleartextPolicy(
    val host: String,
    val allow: Boolean,
)

fun Request.Builder.cleartextPolicy(host: String, allow: Boolean): Request.Builder {
    if (allow) tag(CleartextPolicy::class.java, CleartextPolicy(host, allow))
    return this
}

/** 本机/局域网地址判断：用于「允许本地 HTTP」开关，放行 Ollama 等本机服务。 */
object LocalHosts {
    private val LOCAL_NAMES = setOf("localhost", "127.0.0.1", "::1", "[::1]", "10.0.2.2")

    fun isLocal(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h in LOCAL_NAMES) return true
        if (h.endsWith(".local") || h.endsWith(".localhost")) return true
        return runCatching {
            val address = InetAddress.getByName(h)
            address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress
        }.getOrDefault(false)
    }
}
