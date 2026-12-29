package com.aichat.app.domain.role

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleInteractionProtocolTest {

    @Test
    fun `parses a valid pipe separated event`() {
        val event = RoleInteractionProtocol.parse("evt-42|stage-3|lead|stroke|hair|left|860|0.35")
        assertEquals("evt-42", event?.eventId)
        assertEquals("stage-3", event?.stageSession)
        assertEquals("lead", event?.actorId)
        assertEquals("stroke", event?.gesture)
        assertEquals("hair", event?.region)
        assertEquals("left", event?.side)
        assertEquals(860, event?.durationMs)
        assertEquals(0.35f, event?.intensity)
    }

    @Test
    fun `accepts guest actor at protocol level so the gate can reject it`() {
        val event = RoleInteractionProtocol.parse("evt-1|stage-1|guest|tap|sleeve|right|120|0.2")
        assertEquals("guest", event?.actorId)
    }

    @Test
    fun `rejects malformed events without silent fixes`() {
        assertNull(RoleInteractionProtocol.parse(null))
        assertNull(RoleInteractionProtocol.parse(""))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|left|120"))
        assertNull(RoleInteractionProtocol.parse("evt 1|stage-1|lead|tap|hair|left|120|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage 1|lead|tap|hair|left|120|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|nobody|tap|hair|left|120|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|kiss|hair|left|120|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|camera|left|120|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|up|120|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|left|-1|0.2"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|left|120|1.5"))
        assertNull(RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|left|120|abc"))
        assertNull(RoleInteractionProtocol.parse("a".repeat(300) + "|stage-1|lead|tap|hair|left|120|0.2"))
    }

    @Test
    fun `rejects durations beyond the one hour session bound`() {
        val max = "evt-1|stage-1|lead|tap|hair|left|${RoleInteractionProtocol.MAX_DURATION_MS}|0.2"
        assertTrue(RoleInteractionProtocol.parse(max) != null)
        val tooLong = "evt-1|stage-1|lead|tap|hair|left|${RoleInteractionProtocol.MAX_DURATION_MS + 1}|0.2"
        assertNull(RoleInteractionProtocol.parse(tooLong))
    }

    @Test
    fun `gate accepts only lead events of a mapped friend and dedupes per session`() {
        val gate = RoleInteractionGate()
        val event = RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|left|120|0.2")!!

        assertFalse(gate.accept(null, event, 0))
        assertFalse(gate.accept("f1", event.copy(actorId = "guest"), 0))
        assertTrue(gate.accept("f1", event, 0))
        // 同一好友同一会话同一 eventId：去重拒绝。
        assertTrue(gate.accept("f2", event, 10_000))
        assertFalse(gate.accept("f1", event, 20_000))
        // 页面重载换了会话号，相同 eventId 可再次被接受。
        assertTrue(gate.accept("f1", event.copy(stageSession = "stage-2"), 30_000))
    }

    @Test
    fun `gate enforces cooldown on accepted events and rejected events do not extend it`() {
        val gate = RoleInteractionGate(cooldownMs = 4_000)
        val first = RoleInteractionProtocol.parse("evt-1|stage-1|lead|tap|hair|left|120|0.2")!!
        val second = RoleInteractionProtocol.parse("evt-2|stage-1|lead|tap|hair|left|120|0.2")!!
        val third = RoleInteractionProtocol.parse("evt-3|stage-1|lead|tap|hair|left|120|0.2")!!

        assertTrue(gate.accept("f1", first, 0))
        assertFalse(gate.accept("f1", second, 1_000))
        // 冷却内被拒的事件不刷新计时：从上次接受的 0 起算到 4_000 即可接受。
        assertTrue(gate.accept("f1", third, 4_000))
    }
}
