package com.aichat.app.data.repository

import com.aichat.app.data.local.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPolicyTest {

    private fun msg(
        sender: String = "FRIEND",
        content: String = "回复",
        status: String = "COMPLETE",
        updatedAt: Long = 0,
    ) = MessageEntity(
        id = "m1", threadId = "t1", senderType = sender, senderFriendId = if (sender == "FRIEND") "f1" else null,
        content = content, status = status, createdAt = 1, updatedAt = updatedAt,
    )

    @Test
    fun `effective preview takes content and truncates to 60 chars`() {
        val text = "很长的回复".repeat(30)
        val preview = PreviewPolicy.previewOf(msg(content = text))
        assertEquals(60, preview?.length)
    }

    @Test
    fun `blank error placeholder is not an effective preview`() {
        val failed = msg(content = "", status = "ERROR")
        assertFalse(PreviewPolicy.isEffectivePreview(failed))
        assertEquals("", PreviewPolicy.previewTextOrEmpty(failed))
    }

    @Test
    fun `failed reply with partial content still updates preview`() {
        val failedWithText = msg(content = "部分回答", status = "ERROR")
        assertTrue(PreviewPolicy.isEffectivePreview(failedWithText))
        assertEquals("部分回答", PreviewPolicy.previewTextOrEmpty(failedWithText))
    }

    @Test
    fun `stopped reply with content counts as effective preview`() {
        val stopped = msg(content = "写了一半", status = "STOPPED")
        assertTrue(PreviewPolicy.isEffectivePreview(stopped))
    }

    @Test
    fun `ai reply increments unread only when thread is not visible`() {
        val reply = msg()
        assertTrue(PreviewPolicy.shouldIncrementUnread(reply, isThreadVisibleInForeground = false))
        assertFalse(PreviewPolicy.shouldIncrementUnread(reply, isThreadVisibleInForeground = true))
    }

    @Test
    fun `user messages and empty or failed replies never increment unread`() {
        assertFalse(PreviewPolicy.shouldIncrementUnread(msg(sender = "USER"), false))
        assertFalse(PreviewPolicy.shouldIncrementUnread(msg(content = "", status = "ERROR"), false))
        assertFalse(PreviewPolicy.shouldIncrementUnread(msg(content = "半截", status = "ERROR"), false))
        assertFalse(PreviewPolicy.shouldIncrementUnread(msg(content = "半截", status = "INTERRUPTED"), false))
    }

    @Test
    fun `stopped reply with content increments unread when in background`() {
        assertTrue(PreviewPolicy.shouldIncrementUnread(msg(content = "半截", status = "STOPPED"), false))
    }

    @Test
    fun `preview trims surrounding whitespace`() {
        assertEquals("你好", PreviewPolicy.previewOf(msg(content = "  你好  ")))
    }
}
