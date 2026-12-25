package com.aichat.app.data.remote

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ContentPart
import com.aichat.app.domain.model.ProviderType
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImageMessageProtocolTest {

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

    private val imageMessage = ChatMessage(
        role = ChatRole.USER,
        parts = listOf(
            ContentPart.Text("这是什么？"),
            ContentPart.Image("image/jpeg", "aW1n"),
        ),
    )

    @Test
    fun `openai compat encodes image content part as data url`() = runTest {
        val client = OpenAiCompatClient(OkHttpClient.Builder().build())
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"猫\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
        )
        val runtime = ProviderRuntime(ProviderType.OPENAI_COMPAT, server.url("/v1").toString(), "sk-test")
        val events = client.streamChat(
            runtime,
            ChatRequest(model = "m", messages = listOf(imageMessage)),
        ).toList()
        assertTrue(events.isNotEmpty())

        val body = JsonLenient.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val content = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals(2, content.size)
        val text = content[0].jsonObject
        assertEquals("text", text["type"]!!.jsonPrimitive.content)
        assertEquals("这是什么？", text["text"]!!.jsonPrimitive.content)
        val image = content[1].jsonObject
        assertEquals("image_url", image["type"]!!.jsonPrimitive.content)
        val url = image["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        assertEquals("data:image/jpeg;base64,aW1n", url)
    }

    @Test
    fun `openai compat plain text message stays a string content`() = runTest {
        val client = OpenAiCompatClient(OkHttpClient.Builder().build())
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
        )
        val runtime = ProviderRuntime(ProviderType.OPENAI_COMPAT, server.url("/v1").toString(), "sk-test")
        client.streamChat(
            runtime,
            ChatRequest(model = "m", messages = listOf(ChatMessage.text(ChatRole.USER, "纯文本"))),
        ).toList()
        val body = JsonLenient.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val content = body["messages"]!!.jsonArray[0].jsonObject["content"]!!
        assertTrue(content is JsonPrimitive)
        assertEquals("纯文本", content.jsonPrimitive.content)
    }

    @Test
    fun `anthropic encodes image content part with base64 source`() = runTest {
        val client = AnthropicClient(OkHttpClient.Builder().build())
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n")
        )
        val runtime = ProviderRuntime(ProviderType.ANTHROPIC, server.url("/").toString().trimEnd('/'), "sk-ant")
        client.streamChat(runtime, ChatRequest(model = "claude", messages = listOf(imageMessage), maxTokens = 100)).toList()

        val body = JsonLenient.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val content = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals(2, content.size)
        val image = content[1].jsonObject
        assertEquals("image", image["type"]!!.jsonPrimitive.content)
        val source = image["source"]!!.jsonObject
        assertEquals("base64", source["type"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", source["media_type"]!!.jsonPrimitive.content)
        assertEquals("aW1n", source["data"]!!.jsonPrimitive.content)
    }

    @Test
    fun `anthropic plain text merge preserves string content`() = runTest {
        val client = AnthropicClient(OkHttpClient.Builder().build())
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n")
        )
        val runtime = ProviderRuntime(ProviderType.ANTHROPIC, server.url("/").toString().trimEnd('/'), "sk-ant")
        client.streamChat(
            runtime,
            ChatRequest(
                model = "claude",
                messages = listOf(
                    ChatMessage.text(ChatRole.USER, "第一句"),
                    ChatMessage.text(ChatRole.USER, "第二句"),
                ),
                maxTokens = 100,
            ),
        ).toList()
        val body = JsonLenient.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val content = body["messages"]!!.jsonArray[0].jsonObject["content"]!!
        assertTrue(content is JsonPrimitive)
        assertTrue(content.jsonPrimitive.content.contains("第一句"))
        assertTrue(content.jsonPrimitive.content.contains("第二句"))
    }
}
