package com.aichat.app.domain.prompt

import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ContentPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageContentCodecTest {

    private fun bytes(content: String = "img") = MessageContentCodec.AttachmentBytes(
        mimeType = "image/jpeg",
        path = "attachments/a.jpg",
        bytes = content.toByteArray(),
    )

    @Test
    fun `plain text stays as single text part`() {
        val message = MessageContentCodec.build(ChatRole.USER, "你好", emptyList(), includeImages = true)
        assertEquals(1, message.parts.size)
        assertEquals("你好", message.text)
        assertFalse(message.hasImage)
    }

    @Test
    fun `text and image become text then image parts when included`() {
        val message = MessageContentCodec.build(ChatRole.USER, "看看这张图", listOf(bytes()), includeImages = true)
        assertTrue(message.hasImage)
        assertEquals(2, message.parts.size)
        assertTrue(message.parts[0] is ContentPart.Text)
        val image = message.parts[1] as ContentPart.Image
        assertEquals("image/jpeg", image.mimeType)
        assertEquals("aW1n", image.base64)
    }

    @Test
    fun `image only message keeps a non-empty text placeholder`() {
        val message = MessageContentCodec.build(ChatRole.USER, "", listOf(bytes()), includeImages = true)
        assertTrue(message.hasImage)
        assertTrue(message.parts.any { it is ContentPart.Text })
    }

    @Test
    fun `history images are dropped when includeImages is false`() {
        val message = MessageContentCodec.build(ChatRole.USER, "旧问题", listOf(bytes()), includeImages = false)
        assertFalse(message.hasImage)
        assertEquals(1, message.parts.size)
    }

    @Test
    fun `missing file bytes are skipped`() {
        val missing = MessageContentCodec.AttachmentBytes("image/jpeg", "attachments/missing.jpg", null)
        val message = MessageContentCodec.build(ChatRole.USER, "文字", listOf(missing), includeImages = true)
        assertFalse(message.hasImage)
        assertEquals("文字", message.text)
    }

    @Test
    fun `image token cost is added to estimate`() {
        val textCost = TokenEstimator.estimate("你好") + TokenEstimator.MESSAGE_OVERHEAD
        val message = MessageContentCodec.build(ChatRole.USER, "你好", listOf(bytes()), includeImages = true)
        assertEquals(textCost + TokenEstimator.IMAGE_TOKEN_COST, TokenEstimator.estimate(message))
    }

    @Test
    fun `mime type is derived from path when needed`() {
        assertEquals("image/png", MessageContentCodec.mimeForPath("attachments/a.PNG"))
        assertEquals("image/jpeg", MessageContentCodec.mimeForPath("attachments/a.unknown"))
    }
}
