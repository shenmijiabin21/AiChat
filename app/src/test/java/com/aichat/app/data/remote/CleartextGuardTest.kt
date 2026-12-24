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
    fun `http request allowed after enabling`() {
        val guard = CleartextGuard()
        guard.setAllowCleartext(true)
        server.enqueue(MockResponse().setBody("{}"))
        val client = client(guard)
        val request = Request.Builder().url(server.url("/v1/models")).build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }
    }
}
