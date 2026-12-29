package com.aichat.app.data.rolemodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleOutfitTest {

    @Test
    fun `default outfit is the first item of every slot`() {
        assertEquals("top-cream|bottom-slate|shoes-cocoa", RoleOutfit.DEFAULT)
        assertEquals(RoleOutfit.DEFAULT, RoleOutfit.sanitize(null))
        assertEquals(RoleOutfit.DEFAULT, RoleOutfit.sanitize(""))
        assertTrue(RoleOutfit.isCanonical(RoleOutfit.DEFAULT))
    }

    @Test
    fun `unknown or missing slots fall back to defaults`() {
        assertEquals(
            "top-sailor|bottom-slate|shoes-cocoa",
            RoleOutfit.sanitize("top-sailor"),
        )
        assertEquals(
            "top-cream|bottom-plum|shoes-cocoa",
            RoleOutfit.sanitize("bogus|bottom-plum"),
        )
        assertEquals(RoleOutfit.DEFAULT, RoleOutfit.sanitize("|".repeat(200)))
    }

    @Test
    fun `canonical keys require fixed slot order and known ids`() {
        assertTrue(RoleOutfit.isCanonical("top-sailor|bottom-plum|shoes-ivory"))
        assertFalse(RoleOutfit.isCanonical("shoes-ivory|bottom-plum|top-sailor"))
        assertFalse(RoleOutfit.isCanonical("top-bogus|bottom-slate|shoes-cocoa"))
        assertFalse(RoleOutfit.isCanonical(null))
    }

    @Test
    fun `withItem changes one slot and keeps the rest`() {
        val changed = RoleOutfit.withItem("top-sailor|bottom-slate|shoes-cocoa", "bottom", "bottom-plum")
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", changed)
        assertEquals(changed, RoleOutfit.withItem(changed, "bottom", "bottom-plum"))
        // 未知槽位或不属于该槽位的单品不改动任何内容。
        assertEquals(changed, RoleOutfit.withItem(changed, "hat", "hat-crown"))
        assertEquals(changed, RoleOutfit.withItem(changed, "top", "bottom-plum"))
    }

    @Test
    fun `idsBySlot maps both the sanitized key and arbitrary input`() {
        assertEquals(
            mapOf("top" to "top-ink", "bottom" to "bottom-slate", "shoes" to "shoes-ivory"),
            RoleOutfit.idsBySlot("top-ink|bogus|shoes-ivory"),
        )
    }
}
