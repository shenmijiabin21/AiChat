package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {

    private fun msg(id: String, sender: String, content: String, createdAt: Long) = MessageEntity(
        id = id,
        threadId = "t1",
        senderType = sender,
        senderFriendId = if (sender == "FRIEND") "f1" else null,
        content = content,
        status = "COMPLETE",
        createdAt = createdAt,
    )

    @Test
    fun `replaces char and user placeholders in system prompt`() {
        val prompt = PromptBuilder.buildSystemPrompt("你是{{char}}，用户是{{user}}。", "小艾", userName = "阿明")
        assertTrue(prompt.contains("你是小艾"))
        assertTrue(prompt.contains("用户是阿明"))
        assertTrue(prompt.contains("用户昵称是「阿明」"))
    }

    @Test
    fun `system prompt has default when empty`() {
        val prompt = PromptBuilder.buildSystemPrompt("", "小艾")
        assertTrue(prompt.isNotBlank())
        assertTrue(prompt.contains("AI 助手"))
    }

    @Test
    fun `trims history to last max messages`() {
        val history = (1..10).map { i -> msg("m$i", if (i % 2 == 0) "USER" else "FRIEND", "c$i", i.toLong()) }
        val trimmed = PromptBuilder.trimHistory(history, 3)
        assertEquals(listOf("c8", "c9", "c10"), trimmed.map { it.content })
    }

    @Test
    fun `zero max messages yields empty history`() {
        val history = listOf(msg("m1", "USER", "hi", 1))
        assertEquals(emptyList<MessageEntity>(), PromptBuilder.trimHistory(history, 0))
    }
}
