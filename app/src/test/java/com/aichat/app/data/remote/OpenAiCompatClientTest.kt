package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ProviderType
import com.aichat.app.domain.model.StreamEvent
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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
