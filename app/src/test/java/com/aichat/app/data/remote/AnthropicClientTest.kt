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

class AnthropicClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: AnthropicClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = AnthropicClient(OkHttpClient.Builder().build())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun runtime() = ProviderRuntime(
        type = ProviderType.ANTHROPIC,
        baseUrl = server.url("/").toString().trimEnd('/'),
        apiKey = "sk-ant-test",
    )

    private fun request(messages: List<ChatMessage>) = ChatRequest(
        model = "claude-sonnet-4-5",
        messages = messages,
        maxTokens = 100,
    )

    @Test
    fun `streams text thinking and usage from anthropic sse`() = runTest {
        val body = """
            event: message_start
            data: {"type":"message_start","message":{"id":"m1","usage":{"input_tokens":12,"output_tokens":1}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"先想想"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"你好"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":5}}

            event: message_stop
            data: {"type":"message_stop"}

        """.trimIndent()
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body))

        val messages = listOf(
            ChatMessage.text(ChatRole.SYSTEM, "你是助手"),
            ChatMessage.text(ChatRole.USER, "你好"),
        )
        val events = client.streamChat(runtime(), request(messages)).toList()

        assertEquals(
            listOf(
                StreamEvent.ReasoningDelta("先想想"),
                StreamEvent.ContentDelta("你好"),
                StreamEvent.Usage(12, 5),
                StreamEvent.Done("end_turn"),
                StreamEvent.Done(null),
            ),
            events,
        )

        val recorded = server.takeRequest()
        assertEquals("/v1/messages", recorded.path)
        assertEquals("sk-ant-test", recorded.getHeader("x-api-key"))
        assertEquals("2023-06-01", recorded.getHeader("anthropic-version"))
        val sent = recorded.body.readUtf8()
        assertTrue(sent.contains("\"system\":\"你是助手\""))
        assertTrue(sent.contains("\"max_tokens\":100"))
        assertTrue(sent.contains("\"model\":\"claude-sonnet-4-5\""))
    }

    @Test
    fun `merges adjacent same-role messages and ensures first is user`() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n"
            )
        )

        val messages = listOf(
            ChatMessage.text(ChatRole.USER, "上一句"),
            ChatMessage.text(ChatRole.USER, "这一句"),
        )
        client.streamChat(runtime(), request(messages)).toList()

        val sent = server.takeRequest().body.readUtf8()
        val json = JsonLenient.parseToJsonElement(sent).let { it as kotlinx.serialization.json.JsonObject }
        val array = json["messages"]!!.let { it as kotlinx.serialization.json.JsonArray }
        assertEquals(1, array.size)
        val content = array[0].let { it as kotlinx.serialization.json.JsonObject }["content"]!!.let {
            (it as kotlinx.serialization.json.JsonPrimitive).content
        }
        assertTrue(content.contains("上一句"))
        assertTrue(content.contains("这一句"))
    }

    @Test
    fun `http error surfaces as failed event`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setBody("{\"type\":\"error\",\"error\":{\"type\":\"rate_limit_error\",\"message\":\"Rate limited\"}}")
        )

        val events = client.streamChat(runtime(), request(listOf(ChatMessage.text(ChatRole.USER, "hi")))).toList()

        assertEquals(1, events.size)
        val failed = events.single() as StreamEvent.Failed
        assertEquals(429, failed.code)
        assertEquals("Rate limited", failed.message)
    }

    @Test
    fun `non-stream request returns full content`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"content":[{"type":"thinking","thinking":"想"},{"type":"text","text":"答案"}],"usage":{"input_tokens":4,"output_tokens":2},"stop_reason":"end_turn"}"""
            )
        )

        val events = client.streamChat(
            runtime(),
            ChatRequest(model = "m", messages = listOf(ChatMessage.text(ChatRole.USER, "q")), stream = false),
        ).toList()

        assertEquals(
            listOf(
                StreamEvent.ReasoningDelta("想"),
                StreamEvent.ContentDelta("答案"),
                StreamEvent.Usage(4, 2),
                StreamEvent.Done("end_turn"),
            ),
            events,
        )
    }
}
