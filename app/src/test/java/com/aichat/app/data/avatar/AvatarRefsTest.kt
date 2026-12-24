package com.aichat.app.data.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarRefsTest {

    @Test
    fun `recognizes image refs`() {
        assertTrue(AvatarRefs.isImageRef("avatars/abc.jpg"))
        assertEquals("abc.jpg", AvatarRefs.fileName("avatars/abc.jpg"))
    }

    @Test
    fun `rejects emoji and traversal paths`() {
        assertFalse(AvatarRefs.isImageRef("🙂"))
        assertFalse(AvatarRefs.isImageRef("avatars/../secret"))
        assertFalse(AvatarRefs.isImageRef("avatars/sub/abc.jpg"))
        assertFalse(AvatarRefs.isImageRef("avatars/"))
        assertFalse(AvatarRefs.isImageRef("avatars\\abc.jpg"))
        assertNull(AvatarRefs.fileName("🙂"))
    }

    @Test
    fun `display text falls back for image refs`() {
        assertEquals("🙂", AvatarRefs.displayText("avatars/abc.jpg"))
        assertEquals("🤖", AvatarRefs.displayText("🤖"))
        assertEquals("🙂", AvatarRefs.displayText(""))
    }
}
