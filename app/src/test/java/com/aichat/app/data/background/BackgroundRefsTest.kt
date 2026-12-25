package com.aichat.app.data.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundRefsTest {

    @Test
    fun `recognizes image refs`() {
        assertTrue(BackgroundRefs.isImageRef("backgrounds/abc.jpg"))
        assertEquals("abc.jpg", BackgroundRefs.fileName("backgrounds/abc.jpg"))
    }

    @Test
    fun `rejects empty and traversal paths`() {
        assertFalse(BackgroundRefs.isImageRef(null))
        assertFalse(BackgroundRefs.isImageRef(""))
        assertFalse(BackgroundRefs.isImageRef("backgrounds/../secret"))
        assertFalse(BackgroundRefs.isImageRef("backgrounds/sub/abc.jpg"))
        assertFalse(BackgroundRefs.isImageRef("backgrounds/"))
        assertFalse(BackgroundRefs.isImageRef("backgrounds\\abc.jpg"))
        assertNull(BackgroundRefs.fileName(""))
    }
}
