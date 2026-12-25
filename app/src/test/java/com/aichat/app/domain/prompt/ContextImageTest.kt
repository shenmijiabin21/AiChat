package com.aichat.app.domain.prompt

import com.aichat.app.data.local.AttachmentEntity
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ContentPart
import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextImageTest {

    private fun friend() = Friend(
        id = "f1", name = "小艾", avatar = "🤖", signature = "", status = "online",
        systemPrompt = "你是小艾。", greeting = "", createdAt = 0, updatedAt = 0,
    )

    private fun attachment(id: String = "a1", messageId: String = "m1") = AttachmentEntity(
        id = id, messageId = messageId, mimeType = "image/jpeg",
        filePath = "attachments/$id.jpg", createdAt = 1,
    )

    private fun msg(id: String, sender: String, content: String, at: Long) = MessageEntity(
        id = id, threadId = "t1", senderType = sender, senderFriendId = if (sender == "FRIEND") "f1" else null,
        content = content, status = "COMPLETE", createdAt = at,
    )

    private val loader = HistoryImageLoader { entity ->
        MessageContentCodec.AttachmentBytes(entity.mimeType, entity.filePath, entity.id.toByteArray())
    }

    @Test
    fun `current message image is always attached even when history images are disabled`() {
        val history = listOf(msg("m1", "USER", "看图", 1), msg("m2", "FRIEND", "看到了", 2))
        val current = MessageContentCodec.AttachmentBytes("image/jpeg", "attachments/cur.jpg", byteArrayOf(1))
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = history,
            userMessage = "现在看这张",
            budgetTokens = 10_000,
            currentUserAttachments = listOf(current),
            historyAttachments = mapOf("m1" to listOf(attachment("old", "m1"))),
            historyImageLoader = loader,
            includeHistoryImages = false,
        )
        val currentUser = result.messages.last()
        assertTrue(currentUser.hasImage)
        // 历史图片未发送。
        val historyUser = result.messages.first { it.text == "看图" }
        assertFalse(historyUser.hasImage)
    }

    @Test
    fun `history images are attached when enabled and loader provides bytes`() {
        val history = listOf(msg("m1", "USER", "旧图", 1), msg("m2", "FRIEND", "好的", 2))
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = history,
            userMessage = "继续",
            budgetTokens = 10_000,
            historyAttachments = mapOf("m1" to listOf(attachment("a1", "m1"))),
            historyImageLoader = loader,
            includeHistoryImages = true,
        )
        val historyUser = result.messages.first { it.text == "旧图" }
        assertTrue(historyUser.hasImage)
        assertEquals(1, result.includedImageCount)
    }

    @Test
    fun `history image message is attached when it is the current image message id`() {
        val history = listOf(msg("m1", "USER", "刚发的图", 1))
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = history,
            userMessage = "刚发的图",
            budgetTokens = 10_000,
            historyAttachments = mapOf("m1" to listOf(attachment("a1", "m1"))),
            historyImageLoader = loader,
            includeHistoryImages = false,
            currentImageMessageId = "m1",
        )
        val historyUser = result.messages.first { it.text == "刚发的图" }
        assertTrue(historyUser.hasImage)
    }

    @Test
    fun `tiny budget drops images to keep text within budget`() {
        val current = MessageContentCodec.AttachmentBytes("image/jpeg", "attachments/cur.jpg", byteArrayOf(1))
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = emptyList(),
            userMessage = "文字问题",
            budgetTokens = 200,
            currentUserAttachments = listOf(current),
        )
        val user = result.messages.last()
        assertFalse(user.hasImage)
        assertTrue(result.skippedImageCount >= 1)
    }

    @Test
    fun `image only user message counts image token cost`() {
        val current = MessageContentCodec.AttachmentBytes("image/jpeg", "attachments/cur.jpg", byteArrayOf(1))
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = emptyList(),
            userMessage = "",
            budgetTokens = 10_000,
            currentUserAttachments = listOf(current),
        )
        assertTrue(result.messages.last().hasImage)
        assertTrue(result.messages.last().parts.count { it is ContentPart.Image } == 1)
    }
}
