package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBuilderTest {

    private fun friend() = Friend(
        id = "f1", name = "小艾", avatar = "🤖", signature = "", status = "online",
        systemPrompt = "你是小艾。", greeting = "", createdAt = 0, updatedAt = 0,
    )

    private fun history(count: Int, eachLength: Int = 40): List<MessageEntity> =
        (1..count).map { i ->
            MessageEntity(
                id = "m$i",
                threadId = "t1",
                senderType = if (i % 2 == 0) "USER" else "FRIEND",
                senderFriendId = if (i % 2 == 1) "f1" else null,
                content = "第${i}条".padEnd(eachLength, 'x'),
                status = "COMPLETE",
                createdAt = i.toLong(),
            )
        }

    @Test
    fun `keeps all history when within budget`() {
        val result = ContextBuilder.buildPrivate(friend(), history(4), "现在的问题", budgetTokens = 10_000)
        assertEquals(6, result.messages.size) // system + 4 history + user
        assertEquals(0, result.droppedCount)
        assertEquals("现在的问题", result.messages.last().text)
    }

    @Test
    fun `drops oldest history when budget is tight`() {
        val result = ContextBuilder.buildPrivate(friend(), history(10), "现在的问题", budgetTokens = 60)
        assertTrue(result.droppedCount > 0)
        val contents = result.messages.map { it.text }
        assertFalse(contents.any { it.contains("第1条") })
        assertTrue(contents.any { it.contains("第10条") })
        assertTrue(contents.first().contains("你是小艾"))
        assertEquals("现在的问题", result.messages.last().text)
    }

    @Test
    fun `injects summary into system message when provided`() {
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = history(2),
            userMessage = "继续",
            summary = "之前聊了旅行计划。",
            budgetTokens = 10_000,
        )
        val system = result.messages.first().text
        assertTrue(system.contains("【早期对话摘要】"))
        assertTrue(system.contains("之前聊了旅行计划。"))
        assertTrue(result.usedSummary)
    }

    @Test
    fun `injects enabled memories into system message`() {
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = history(2),
            userMessage = "继续",
            memories = listOf("用户喜欢猫", "用户是程序员"),
            budgetTokens = 10_000,
        )
        val system = result.messages.first().text
        assertTrue(system.contains("【关于用户的长期记忆】"))
        assertTrue(system.contains("- 用户喜欢猫"))
        assertTrue(system.contains("- 用户是程序员"))
    }

    @Test
    fun `skips non complete or stopped messages`() {
        val list = history(3) + MessageEntity(
            id = "err", threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
            content = "失败的", status = "ERROR", createdAt = 99,
        )
        val result = ContextBuilder.buildPrivate(friend(), list, "q", budgetTokens = 10_000)
        assertFalse(result.messages.any { it.text == "失败的" })
    }

    @Test
    fun `always keeps current user message even when over budget`() {
        val result = ContextBuilder.buildPrivate(friend(), history(20), "当前问题".repeat(200), budgetTokens = 10)
        assertEquals("当前问题".repeat(200), result.messages.last().text)
        assertTrue(result.messages.size >= 2)
    }
}
