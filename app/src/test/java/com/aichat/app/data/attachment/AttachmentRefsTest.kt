package com.aichat.app.data.attachment

import com.aichat.app.data.repository.BackupValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentRefsTest {

    @Test
    fun `accepts attachments directory with safe file names`() {
        assertTrue(AttachmentRefs.isAttachmentRef("attachments/abc.jpg"))
        assertTrue(AttachmentRefs.isAttachmentRef("attachments/1234-uuid.jpeg"))
        assertEquals("abc.jpg", AttachmentRefs.fileName("attachments/abc.jpg"))
    }

    @Test
    fun `rejects traversal and other directories`() {
        assertFalse(AttachmentRefs.isAttachmentRef("attachments/../secret.jpg"))
        assertFalse(AttachmentRefs.isAttachmentRef("attachments/sub/abc.jpg"))
        assertFalse(AttachmentRefs.isAttachmentRef("attachments\\abc.jpg"))
        assertFalse(AttachmentRefs.isAttachmentRef("avatars/abc.jpg"))
        assertFalse(AttachmentRefs.isAttachmentRef("attachments/"))
        assertFalse(AttachmentRefs.isAttachmentRef("attachments/a b.jpg"))
        assertFalse(AttachmentRefs.isAttachmentRef(null))
        assertNull(AttachmentRefs.fileName("attachments/..\\x"))
    }

    @Test
    fun `backup validator accepts attachment media paths but not traversal`() {
        assertTrue(BackupValidator.isSafeMediaPath("attachments/abc.jpg"))
        assertFalse(BackupValidator.isSafeMediaPath("attachments/../evil.jpg"))
        assertFalse(BackupValidator.isSafeMediaPath("attachments/nested/a.jpg"))
    }
}
