package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ProviderType
import com.aichat.app.domain.model.StreamEvent
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiCompatClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OpenAiCompatClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OpenAiCompatClient(OkHttpClient.Builder().build())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun runtime(apiKey: String = "sk-test") = ProviderRuntime(
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = server.url("/v1").toString(),
        apiKey = apiKey,
    )

    private fun request() = ChatRequest(
        model = "test-model",
        messages = listOf(ChatMessage.text(ChatRole.USER, "hi")),
    )

    @Test
    fun `streams content deltas and done marker`() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\" world\"},\"finish_reason\":\"stop\"}]}\n\n" +
                        "data: [DONE]\n\n"
                )
        )

        val events = client.streamChat(runtime(), request()).toList()

        assertEquals(
            listOf(
                StreamEvent.ContentDelta("Hello"),
                StreamEvent.ContentDelta(" world"),
                StreamEvent.Done("stop"),
                StreamEvent.Done(null),
            ),
            events,
        )
        val recorded = server.takeRequest()
        assertEquals("Bearer sk-test", recorded.getHeader("Authorization"))
        assertEquals("/v1/chat/completions", recorded.path)
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"model\":\"test-model\""))
        assertTrue(body.contains("\"stream\":true"))
    }

    @Test
    fun `http error is emitted as failed event`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("{\"error\":{\"message\":\"Incorrect API key\"}}")
        )

        val events = client.streamChat(runtime(apiKey = "bad"), request()).toList()

        assertEquals(1, events.size)
        val failed = events.single() as StreamEvent.Failed
        assertEquals(401, failed.code)
        assertEquals("Incorrect API key", failed.message)
    }

    @Test
    fun `reasoning and usage deltas are parsed`() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"思考\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"答\"}}],\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":5}" + "}\n\n" +
                        "data: [DONE]\n\n"
                )
        )

        val events = client.streamChat(runtime(), request()).toList()

        assertEquals(
            listOf(
                StreamEvent.ReasoningDelta("思考"),
                StreamEvent.ContentDelta("答"),
                StreamEvent.Usage(3, 5),
                StreamEvent.Done(null),
            ),
            events,
        )
    }

    /**
     * 网关在每个分片里显式发 null（usage / logprobs / function_call / finish_reason），
     * 最后一个分片用空 choices 携带 usage；这些都不能让解析抛异常。
     */
    @Test
    fun `gateway chunks with explicit nulls and a usage-only last chunk are parsed`() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\",\"function_call\":null}," +
                        "\"finish_reason\":null,\"logprobs\":null}],\"usage\":null}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"\",\"reasoning_content\":\"The\"}," +
                        "\"finish_reason\":null,\"logprobs\":null}],\"usage\":null}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"},\"finish_reason\":null}],\"usage\":null}\n\n" +
                        "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                        "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":42,\"completion_tokens\":35}}\n\n" +
                        "data: [DONE]\n\n"
                )
        )

        val events = client.streamChat(runtime(), request()).toList()

        assertEquals(
            listOf(
                StreamEvent.ReasoningDelta("The"),
                StreamEvent.ContentDelta("Hi"),
                StreamEvent.Done("stop"),
                StreamEvent.Usage(42, 35),
                StreamEvent.Done(null),
            ),
            events,
        )
    }

    @Test
    fun `non-stream response with explicit nulls is parsed`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"choices":[{"message":{"role":"assistant","content":"Hi","reasoning_content":null,""" +
                    """"function_call":null},"finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":2}}"""
            )
        )

        val events = client.streamChat(
            runtime(),
            ChatRequest(model = "test-model", messages = listOf(ChatMessage.text(ChatRole.USER, "hi")), stream = false),
        ).toList()

        assertEquals(
            listOf(
                StreamEvent.ContentDelta("Hi"),
                StreamEvent.Usage(1, 2),
                StreamEvent.Done("stop"),
            ),
            events,
        )
    }

    /** 测试连接从 viewModelScope（主线程）调用，阻塞的网络请求必须离开调用线程。 */
    @Test
    fun `test connection performs the network call off the caller thread`() = runTest {
        val caller = Executors.newSingleThreadExecutor { r -> Thread(r, "caller-main") }.asCoroutineDispatcher()
        val networkThread = AtomicReference<String>()
        val api = OpenAiCompatClient(
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    networkThread.set(Thread.currentThread().name)
                    chain.proceed(chain.request())
                }
                .build(),
        )
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"m"}]}"""))

        val result = try {
            withContext(caller) { api.testConnection(runtime()) }
        } finally {
            caller.close()
        }

        assertTrue(result is RemoteResult.Success)
        assertNotEquals("caller-main", networkThread.get())
    }

    @Test
    fun `listModels parses and sorts model ids`() = runTest {
        server.enqueue(
            MockResponse().setBody("{\"data\":[{\"id\":\"gpt-b\"},{\"id\":\"gpt-a\"}]}")
        )

        val result = client.listModels(runtime())

        assertTrue(result is RemoteResult.Success)
        assertEquals(listOf("gpt-a", "gpt-b"), (result as RemoteResult.Success).value)
        assertEquals("/v1/models", server.takeRequest().path)
    }

    @Test
    fun `testConnection maps 500 to failure with server message`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("{\"message\":\"boom\"}"))

        val result = client.testConnection(runtime())

        assertTrue(result is RemoteResult.Failure)
        assertEquals(500, (result as RemoteResult.Failure).code)
        assertEquals("boom", result.message)
    }
}
