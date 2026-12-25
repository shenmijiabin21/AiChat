package com.aichat.app.domain.export

import com.aichat.app.data.local.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatExporterTest {

    private fun msg(
        id: String,
        sender: String,
        content: String,
        status: String = "COMPLETE",
        senderFriendId: String? = null,
        active: Boolean = true,
        reasoning: String? = null,
        error: String? = null,
    ) = MessageEntity(
        id = id, threadId = "t1", senderType = sender, senderFriendId = senderFriendId,
        content = content, status = status, createdAt = 1_000, updatedAt = 1_000,
        activeVersion = active, reasoningContent = reasoning, errorMessage = error,
    )

    private val messages = listOf(
        msg("m1", "USER", "你好"),
        msg("m2", "FRIEND", "你好呀", reasoning = "思考一下"),
        msg("m3", "USER", "被停止的问题"),
        msg("m4", "FRIEND", "半截回答", status = "STOPPED"),
        msg("m5", "FRIEND", "失败", status = "ERROR", error = "网络超时"),
    )

    @Test
    fun `markdown export includes title header senders and reasoning`() {
        val md = ChatExporter.export(
            format = ChatExporter.Format.MARKDOWN,
            title = "与小艾的聊天",
            friendName = "小艾",
            groupMembers = emptyMap(),
            messages = messages,
            userName = "我",
        )
        assertTrue(md.startsWith("# 与小艾的聊天"))
        assertTrue(md.contains("### 我"))
        assertTrue(md.contains("### 小艾"))
        assertTrue(md.contains("> 思考：思考一下"))
        assertTrue(md.contains("（已停止生成）"))
        assertTrue(md.contains("生成失败：网络超时"))
        assertTrue(md.contains("你好呀"))
    }

    @Test
    fun `text export uses bracketed timestamps and plain lines`() {
        val txt = ChatExporter.export(
            format = ChatExporter.Format.TEXT,
            title = "群聊",
            friendName = null,
            groupMembers = mapOf("f1" to "小艾", "f2" to "翻译官"),
            messages = messages.map { if (it.senderFriendId == null) it.copy(senderFriendId = "f1") else it },
            userName = "我",
        )
        assertTrue(txt.contains("[01-01 00:00] 我：") || txt.contains("] 我："))
        assertTrue(txt.contains("小艾："))
        assertTrue(txt.contains("（已停止生成）"))
        assertFalse(txt.startsWith("#"))
    }

    @Test
    fun `group export resolves member names by senderFriendId`() {
        val md = ChatExporter.export(
            format = ChatExporter.Format.MARKDOWN,
            title = "群聊",
            friendName = null,
            groupMembers = mapOf("f2" to "翻译官"),
            messages = listOf(msg("m1", "FRIEND", "Hi", senderFriendId = "f2")),
            userName = "我",
        )
        assertTrue(md.contains("### 翻译官"))
    }

    @Test
    fun `exportable filters streaming and inactive and blank messages`() {
        val list = listOf(
            msg("a", "USER", "ok"),
            msg("b", "FRIEND", "进行中", status = "STREAMING"),
            msg("c", "FRIEND", "旧版本", active = false),
            msg("d", "FRIEND", "   "),
            msg("e", "FRIEND", "", status = "ERROR", error = "失败"),
        )
        assertEquals(listOf("a", "e"), ChatExporter.exportableMessages(list).map { it.id })
    }

    @Test
    fun `suggested filename sanitizes illegal characters`() {
        assertEquals("a_b_c.md", ChatExporter.suggestedFileName("a/b:c", ChatExporter.Format.MARKDOWN))
        assertEquals("chat.txt", ChatExporter.suggestedFileName("   ", ChatExporter.Format.TEXT))
    }

    @Test
    fun `image only messages are exportable and marked in output`() {
        val imageOnly = msg("img", "USER", "", ).copy(contentType = "IMAGE")
        val mixed = msg("mix", "USER", "看看这张").copy(contentType = "MIXED")
        assertEquals(listOf("img", "mix"), ChatExporter.exportableMessages(listOf(imageOnly, mixed)).map { it.id })
        val txt = ChatExporter.export(
            format = ChatExporter.Format.TEXT,
            title = "聊天", friendName = "小艾", groupMembers = emptyMap(),
            messages = listOf(imageOnly, mixed), userName = "我",
        )
        assertTrue(txt.contains("[图片消息]"))
        assertTrue(txt.contains("看看这张"))
    }
}
