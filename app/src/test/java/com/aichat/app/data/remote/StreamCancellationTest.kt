package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ProviderType
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class StreamCancellationTest {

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

    private fun runtime(basePath: String = "/v1") = ProviderRuntime(
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = server.url(basePath).toString(),
        apiKey = "sk-test",
    )

    private fun request() = ChatRequest(
        model = "test-model",
        messages = listOf(ChatMessage.text(ChatRole.USER, "hi")),
    )

    /**
     * 服务端持续推流但不再结束；用户停止后应尽快结束，底层 OkHttp Call 必须被 cancel（而不是等读超时）。
     * 用较短的读超时区分：若取消没有打断 Call，这里会等到 SocketTimeout 才返回。
     */
    @Test
    fun `cancelling flow cancels underlying okhttp call`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"持续\"}}]}\n\n")
                .setSocketPolicy(SocketPolicy.KEEP_OPEN)
        )
        val client = OpenAiCompatClient(
            OkHttpClient.Builder()
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        )
        var received = 0
        val job = launch(Dispatchers.IO) {
            try {
                client.streamChat(runtime(), request()).collect { event ->
                    when (event) {
                        is StreamEvent.ContentDelta -> received++
                        else -> Unit
                    }
                }
            } catch (_: CancellationException) {
                // 取消按预期传播。
            }
        }
        // 等待首条内容到达。
        val deadline = System.currentTimeMillis() + 5_000
        while (received == 0 && System.currentTimeMillis() < deadline) delay(20)
        assertTrue("expected at least one delta before cancel", received >= 1)

        val started = System.currentTimeMillis()
        job.cancelAndJoin()
        val elapsed = System.currentTimeMillis() - started
        assertTrue("cancel should interrupt the stream quickly, took ${elapsed}ms", elapsed < 3_000)
        withTimeout(2_000) {
            // 连接应已关闭；再取请求确认连接确实发出过。
            server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS)
        }
        Unit
    }

    @Test
    fun `non-sse error payload with explicit nulls does not crash`() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"ok","reasoning_content":null,"function_call":null},"finish_reason":"stop"}],"usage":null}""")
        )
        val events = OpenAiCompatClient(OkHttpClient.Builder().build())
            .streamChat(runtime(), request().copy(stream = false)).toList()
        assertTrue(events.any { it is StreamEvent.ContentDelta && it.text == "ok" })
        assertTrue(events.any { it is StreamEvent.Done })
    }

    @Test
    fun `missing fields and unknown chunk shapes are ignored safely`() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {}\n\n" +
                    "data: {\"choices\":null}\n\n" +
                    "data: {\"choices\":[\"not-an-object\"]}\n\n" +
                    "data: {\"choices\":[{\"delta\":null,\"finish_reason\":null}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"最后\"}}]}\n\n" +
                    "data: [DONE]\n\n"
            )
        )
        val events = OpenAiCompatClient(OkHttpClient.Builder().build())
            .streamChat(runtime(), request()).toList()
        assertEquals(listOf(StreamEvent.ContentDelta("最后"), StreamEvent.Done(null)), events)
    }

    @Test
    fun `stream that ends without DONE still completes with collected content`() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"半截\"},\"finish_reason\":\"length\"}]}\n\n")
        )
        val events = OpenAiCompatClient(OkHttpClient.Builder().build())
            .streamChat(runtime(), request()).toList()
        assertTrue(events.any { it is StreamEvent.ContentDelta && it.text == "半截" })
        assertTrue(events.any { it is StreamEvent.Done && it.finishReason == "length" })
    }

    @Test
    fun `unexpected disconnect surfaces as failed event`() = runBlocking {
        val body = "data: {\"choices\":[{\"delta\":{\"content\":\"开头\"}}]}\n\n" + "x".repeat(4096)
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(body)
                .throttleBody(64, 200, java.util.concurrent.TimeUnit.MILLISECONDS)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        val events = OpenAiCompatClient(OkHttpClient.Builder().build())
            .streamChat(runtime(), request()).toList()
        assertTrue(events.last() is StreamEvent.Failed)
    }

    @Test
    fun `redirect to another http host is still blocked by cleartext guard`() = runBlocking {
        val guard = CleartextGuard()
        val client = OkHttpClient.Builder().addNetworkInterceptor(guard).build()
        // 起始请求显式允许 localhost；服务端 302 到 127.0.0.1（另一个主机）。
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://127.0.0.1:${server.port}/v1/models"))
        val request = okhttp3.Request.Builder()
            .url(server.url("/v1/models"))
            .cleartextPolicy("localhost", allow = true)
            .build()
        try {
            client.newCall(request).execute().close()
            fail("redirect to another cleartext host must be blocked")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("明文 HTTP"))
        }
    }

    @Test
    fun `default http provider without policy is blocked`() = runBlocking {
        val guard = CleartextGuard()
        val client = OkHttpClient.Builder().addNetworkInterceptor(guard).build()
        val request = okhttp3.Request.Builder().url(server.url("/v1/models")).build()
        try {
            client.newCall(request).execute().close()
            fail("expected cleartext block")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("明文 HTTP"))
        }
    }

    @Test
    fun `provider with allow cleartext false still blocks http even with policy flag off`() = runBlocking {
        val guard = CleartextGuard()
        val client = OkHttpClient.Builder().addNetworkInterceptor(guard).build()
        server.enqueue(MockResponse().setBody("{}"))
        val allowed = okhttp3.Request.Builder()
            .url(server.url("/v1/models"))
            .cleartextPolicy("localhost", allow = false)
            .build()
        try {
            client.newCall(allowed).execute().close()
            fail("expected cleartext block")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("明文 HTTP"))
        }
        assertFalse(guard.let { LocalHosts.isLocal("api.openai.com") })
    }
}
