package com.aichat.app.domain.group

import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupReplyOrchestratorTest {

    private fun friend(id: String, name: String) = Friend(
        id = id, name = name, avatar = "🙂", signature = "", status = "online",
        systemPrompt = "人设", greeting = "", createdAt = 0, updatedAt = 0,
    )

    private val members = listOf(
        friend("f1", "小艾"),
        friend("f2", "翻译官"),
        friend("f3", "代码导师"),
    )

    @Test
    fun `no mention means everyone replies in member order`() {
        val responders = GroupReplyOrchestrator.decideResponders("大家好，今天聊点什么？", members)
        assertEquals(listOf("小艾", "翻译官", "代码导师"), responders.map { it.name })
    }

    @Test
    fun `mention selects only mentioned member`() {
        val responders = GroupReplyOrchestrator.decideResponders("@翻译官 帮我翻译一句", members)
        assertEquals(listOf("翻译官"), responders.map { it.name })
    }

    @Test
    fun `multiple mentions keep member order`() {
        val responders = GroupReplyOrchestrator.decideResponders("@代码导师 @小艾 你们两个说说", members)
        assertEquals(listOf("小艾", "代码导师"), responders.map { it.name })
    }

    @Test
    fun `mention with unknown name falls back to everyone`() {
        val responders = GroupReplyOrchestrator.decideResponders("@路人甲 在吗", members)
        assertEquals(3, responders.size)
    }

    @Test
    fun `mention followed by punctuation is recognized`() {
        val responders = GroupReplyOrchestrator.decideResponders("@小艾，你好", members)
        assertEquals(listOf("小艾"), responders.map { it.name })
    }

    @Test
    fun `duplicate mentions count once`() {
        val responders = GroupReplyOrchestrator.decideResponders("@小艾 @小艾 喂", members)
        assertEquals(listOf("小艾"), responders.map { it.name })
    }

    @Test
    fun `longer nickname wins when prefix matches`() {
        val list = listOf(friend("a", "小艾"), friend("b", "小艾同学"))
        val responders = GroupReplyOrchestrator.decideResponders("@小艾同学 帮忙", list)
        assertEquals(listOf("小艾同学"), responders.map { it.name })
    }

    @Test
    fun `reply count is capped`() {
        val many = (1..12).map { friend("f$it", "成员$it") }
        val responders = GroupReplyOrchestrator.decideResponders("都说两句", many, maxReplyPerRound = 5)
        assertEquals(5, responders.size)
    }

    @Test
    fun `empty members yields empty responders`() {
        assertTrue(GroupReplyOrchestrator.decideResponders("@小艾", emptyList()).isEmpty())
        assertTrue(GroupReplyOrchestrator.decideResponders("hi", emptyList()).isEmpty())
    }

    @Test
    fun `strip mentions removes at tokens`() {
        assertEquals("帮我翻译一句", GroupReplyOrchestrator.stripMentions("@翻译官 帮我翻译一句"))
        assertEquals("你好", GroupReplyOrchestrator.stripMentions("@小艾，你好"))
    }
}
