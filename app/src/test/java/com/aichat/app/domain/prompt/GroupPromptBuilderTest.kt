package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupPromptBuilderTest {

    private fun friend(id: String, name: String, prompt: String = "你是$name。") = Friend(
        id = id, name = name, avatar = "🙂", signature = "", status = "online",
        systemPrompt = prompt, greeting = "", createdAt = 0, updatedAt = 0,
    )

    private val a = friend("f1", "小艾")
    private val b = friend("f2", "翻译官")
    private val members = listOf(a, b)

    private fun msg(id: String, sender: String, content: String, friendId: String? = null, at: Long) = MessageEntity(
        id = id, threadId = "g1", senderType = sender, senderFriendId = friendId,
        content = content, status = "COMPLETE", createdAt = at,
    )

    @Test
    fun `system prompt includes persona and group instructions`() {
        val result = GroupPromptBuilder.buildForMember(
            speaker = a, members = members, history = emptyList(),
            userName = "阿明",
        )
        val system = result.messages.first().text
        assertTrue(system.contains("你是小艾"))
        assertTrue(system.contains("群聊说明"))
        assertTrue(system.contains("翻译官"))
        assertTrue(system.contains("[昵称] 内容"))
    }

    @Test
    fun `own messages are assistant, others and user are prefixed user`() {
        val history = listOf(
            msg("m1", "USER", "你们好", at = 1),
            msg("m2", "FRIEND", "你好呀", friendId = "f1", at = 2),
            msg("m3", "FRIEND", "Hi", friendId = "f2", at = 3),
        )
        val result = GroupPromptBuilder.buildForMember(speaker = a, members = members, history = history, userName = "阿明")
        // system, user(hi), assistant(own), user(other), turn prompt
        assertEquals(5, result.messages.size)
        assertEquals("system", result.messages[0].role.name.lowercase())
        assertEquals("[阿明] 你们好", result.messages[1].text)
        assertEquals("assistant", result.messages[2].role.name.lowercase())
        assertEquals("你好呀", result.messages[2].text)
        assertEquals("[翻译官] Hi", result.messages[3].text)
        assertTrue(result.messages.last().text.contains("轮到你了"))
    }

    @Test
    fun `adjacent other-member messages merge into a single user message`() {
        val history = listOf(
            msg("m1", "FRIEND", "我说一句", friendId = "f2", at = 1),
            msg("m2", "FRIEND", "我再补一句", friendId = "f2", at = 2),
        )
        val result = GroupPromptBuilder.buildForMember(speaker = a, members = members, history = history)
        val userMessages = result.messages.filter { it.role.name == "USER" }
        // 只有一条合并后的历史 user + 末尾 turn prompt
        assertEquals(2, userMessages.size)
        assertTrue(userMessages.first().text.contains("[翻译官] 我说一句"))
        assertTrue(userMessages.first().text.contains("[翻译官] 我再补一句"))
    }

    @Test
    fun `first assistant message is preceded by a placeholder user message`() {
        val history = listOf(msg("m1", "FRIEND", "我先说", friendId = "f1", at = 1))
        val result = GroupPromptBuilder.buildForMember(speaker = a, members = members, history = history)
        // system, placeholder user, assistant, turn prompt
        assertEquals("user", result.messages[1].role.name.lowercase())
        assertEquals("assistant", result.messages[2].role.name.lowercase())
    }

    @Test
    fun `memories and summary are appended to system`() {
        val result = GroupPromptBuilder.buildForMember(
            speaker = a, members = members, history = emptyList(),
            memories = listOf("用户喜欢猫"), summary = "之前聊了旅行",
        )
        val system = result.messages.first().text
        assertTrue(system.contains("【关于用户的长期记忆】"))
        assertTrue(system.contains("- 用户喜欢猫"))
        assertTrue(system.contains("【早期对话摘要】"))
        assertTrue(system.contains("之前聊了旅行"))
    }
}
