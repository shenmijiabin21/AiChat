package com.aichat.app.domain.chat

import com.aichat.app.data.local.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageVersioningTest {

    private fun msg(
        id: String,
        sender: String = "FRIEND",
        content: String = "内容",
        status: String = "COMPLETE",
        group: String? = null,
        index: Int = 0,
        active: Boolean = true,
    ) = MessageEntity(
        id = id, threadId = "t1", senderType = sender, senderFriendId = "f1",
        content = content, status = status, createdAt = index.toLong(),
        replyGroupId = group, variantIndex = index, activeVersion = active,
    )

    @Test
    fun `user message group id is its own id`() {
        assertEquals("m1", MessageVersioning.groupIdForUserMessage("m1"))
    }

    @Test
    fun `next variant index is max plus one`() {
        assertEquals(0, MessageVersioning.nextVariantIndex(emptyList()))
        assertEquals(3, MessageVersioning.nextVariantIndex(listOf(msg("a", group = "g", index = 0), msg("b", group = "g", index = 2))))
    }

    @Test
    fun `activeMessages keeps active variant per sender type within a group`() {
        val list = listOf(
            msg("a", sender = "USER", content = "q", group = "a", index = 0, active = true),
            msg("r1", content = "old", group = "a", index = 0, active = false),
            msg("r2", content = "new", group = "a", index = 1, active = true),
        )
        // 用户版本组与 AI 版本组独立：a 和 r2 都保留。
        assertEquals(listOf("a", "r2"), MessageVersioning.activeMessages(list).map { it.id })
    }

    @Test
    fun `user edit variants are independent from ai reply variants`() {
        val list = listOf(
            msg("u1", sender = "USER", content = "原问题", group = "g", index = 0, active = false),
            msg("u2", sender = "USER", content = "编辑后", group = "g", index = 1, active = true),
            msg("r1", content = "回答", group = "g", index = 0, active = true),
        )
        assertEquals(listOf("u2", "r1"), MessageVersioning.activeMessages(list).map { it.id })
    }

    @Test
    fun `group without active variant falls back to lowest variant index`() {
        val list = listOf(
            msg("r1", group = "g", index = 0, active = false),
            msg("r2", group = "g", index = 1, active = false),
        )
        assertEquals(listOf("r1"), MessageVersioning.activeMessages(list).map { it.id })
    }

    @Test
    fun `neighbor variant moves within sorted group and returns null at edges`() {
        val group = listOf(
            msg("r1", group = "g", index = 0),
            msg("r2", group = "g", index = 1),
            msg("r3", group = "g", index = 2),
        )
        assertEquals("r2", MessageVersioning.neighborVariant(group, "r1", 1)?.id)
        assertEquals("r2", MessageVersioning.neighborVariant(group, "r3", -1)?.id)
        assertNull(MessageVersioning.neighborVariant(group, "r1", -1))
        assertNull(MessageVersioning.neighborVariant(group, "r3", 1))
        assertNull(MessageVersioning.neighborVariant(group, "missing", 1))
    }

    @Test
    fun `context usability excludes inactive empty error and interrupted variants`() {
        assertTrue(MessageVersioning.isUsableInContext(msg("a"), includeStopped = false))
        assertFalse(MessageVersioning.isUsableInContext(msg("a", active = false), false))
        assertFalse(MessageVersioning.isUsableInContext(msg("a", content = "  "), false))
        assertFalse(MessageVersioning.isUsableInContext(msg("a", status = "ERROR"), false))
        assertFalse(MessageVersioning.isUsableInContext(msg("a", status = "INTERRUPTED"), false))
        assertFalse(MessageVersioning.isUsableInContext(msg("a", status = "STOPPED"), false))
        assertTrue(MessageVersioning.isUsableInContext(msg("a", status = "STOPPED"), includeStopped = true))
    }
}
