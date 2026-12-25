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
    fun `oversized current user message is shortened and no history is kept`() {
        val result = ContextBuilder.buildPrivate(friend(), history(20), "当前问题".repeat(200), budgetTokens = 10)
        // 当前输入超预算时缩短而不是原样保留，历史全部裁剪。
        assertTrue(result.shortenedUser)
        assertTrue(result.messages.last().text.length < "当前问题".repeat(200).length)
        assertTrue(result.messages.last().text.length > 0)
        assertEquals(20, result.droppedCount)
        assertTrue(result.messages.size >= 2)
    }

    @Test
    fun `history after summary cursor is sent instead of already summarized messages`() {
        val list = history(5) // m1..m5
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = list,
            userMessage = "新问题",
            summary = "早期摘要",
            summaryCursorId = "m3",
            budgetTokens = 10_000,
        )
        val texts = result.messages.map { it.text }
        assertFalse(texts.any { it.contains("第1条") || it.contains("第2条") || it.contains("第3条") })
        assertTrue(texts.any { it.contains("第4条") })
        assertTrue(texts.any { it.contains("第5条") })
        assertTrue(texts.first().contains("早期摘要"))
    }

    @Test
    fun `stopped replies are excluded from context by default`() {
        val list = history(2) + MessageEntity(
            id = "s1", threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
            content = "被停止的半截", status = "STOPPED", createdAt = 50,
        )
        val excluded = ContextBuilder.buildPrivate(friend(), list, "q", budgetTokens = 10_000)
        assertFalse(excluded.messages.any { it.text == "被停止的半截" })
        val included = ContextBuilder.buildPrivate(friend(), list, "q", budgetTokens = 10_000, includeStopped = true)
        assertTrue(included.messages.any { it.text == "被停止的半截" })
    }

    @Test
    fun `interrupted messages are excluded from context`() {
        val list = history(2) + MessageEntity(
            id = "i1", threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
            content = "中断内容", status = "INTERRUPTED", createdAt = 50,
        )
        val result = ContextBuilder.buildPrivate(friend(), list, "q", budgetTokens = 10_000)
        assertFalse(result.messages.any { it.text == "中断内容" })
    }

    @Test
    fun `first history message over budget is not kept unconditionally`() {
        val huge = listOf(
            MessageEntity(
                id = "huge", threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
                content = "超长历史".repeat(500), status = "COMPLETE", createdAt = 1,
            ),
            MessageEntity(
                id = "small", threadId = "t1", senderType = "USER", senderFriendId = null,
                content = "短消息", status = "COMPLETE", createdAt = 2,
            ),
        )
        val result = ContextBuilder.buildPrivate(friend(), huge, "q", budgetTokens = 500)
        val texts = result.messages.map { it.text }
        assertFalse(texts.any { it.contains("超长历史") })
        assertTrue(texts.any { it == "短消息" })
    }

    @Test
    fun `truncateText respects token budget`() {
        val text = "中文内容".repeat(100)
        val truncated = ContextBuilder.truncateText(text, 50)
        assertTrue(TokenEstimator.estimate(truncated) <= 60)
        assertTrue(truncated.endsWith("…[内容过长已截断]"))
    }

    @Test
    fun `capability prompt is appended to system message when provided`() {
        val result = ContextBuilder.buildPrivate(
            friend = friend(),
            history = history(2),
            userMessage = "出题",
            capabilityPrompt = "【互动卡片：随堂练习】……",
            budgetTokens = 10_000,
        )
        val system = result.messages.first().text
        assertTrue(system.contains("【互动卡片：随堂练习】"))
    }

    @Test
    fun `empty capability prompt does not change system message`() {
        val result = ContextBuilder.buildPrivate(friend(), history(2), "q", budgetTokens = 10_000)
        assertFalse(result.messages.first().text.contains("【互动卡片"))
    }
}
