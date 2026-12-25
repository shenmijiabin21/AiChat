package com.aichat.app.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException

class CleartextGuardTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(guard: CleartextGuard) = OkHttpClient.Builder().addInterceptor(guard).build()

    @Test
    fun `http request blocked by default`() {
        val guard = CleartextGuard()
        val client = client(guard)
        val request = Request.Builder().url(server.url("/v1/models")).build()
        try {
            client.newCall(request).execute()
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("明文 HTTP"))
        }
    }

    @Test
    fun `http request allowed after enabling local cleartext`() {
        val guard = CleartextGuard()
        guard.setAllowCleartextLocal(true)
        server.enqueue(MockResponse().setBody("{}"))
        val client = client(guard)
        val request = Request.Builder().url(server.url("/v1/models")).build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }
    }

    /** 渠道显式允许明文时，只放行它自己的主机；请求到另一主机仍被拒绝。 */
    @Test
    fun `provider cleartext policy only allows its own host`() {
        val guard = CleartextGuard()
        server.enqueue(MockResponse().setBody("{}"))
        val client = OkHttpClient.Builder().addNetworkInterceptor(guard).build()

        val allowed = Request.Builder()
            .url(server.url("/v1/models"))
            .cleartextPolicy("localhost", allow = true)
            .build()
        client.newCall(allowed).execute().use { assertEquals(200, it.code) }

        // 同一客户端换到另一个主机名（127.0.0.1）且未开启本地明文：必须被拒绝。
        val otherHostUrl = server.url("/v1/models").newBuilder().host("127.0.0.1").build()
        val denied = Request.Builder().url(otherHostUrl).build()
        try {
            client.newCall(denied).execute()
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("明文 HTTP"))
        }
    }

    @Test
    fun `local mode allows loopback and private addresses but not public hosts`() {
        assertTrue(LocalHosts.isLocal("localhost"))
        assertTrue(LocalHosts.isLocal("127.0.0.1"))
        assertTrue(LocalHosts.isLocal("::1"))
        assertTrue(LocalHosts.isLocal("192.168.1.10"))
        assertTrue(LocalHosts.isLocal("ollama.local"))
        assertTrue(!LocalHosts.isLocal("api.openai.com"))
    }
}
