package com.aichat.app.data.remote

import com.aichat.app.data.remote.SseParser.Event
import org.junit.Assert.assertEquals
import org.junit.Test

class SseParserTest {

    @Test
    fun `parses basic data events`() {
        val body = """
            data: {"a":1}

            data: {"a":2}

            data: [DONE]
        """.trimIndent()
        val events = SseParser.parse(body)
        assertEquals(3, events.size)
        assertEquals("""{"a":1}""", events[0].data)
        assertEquals("""{"a":2}""", events[1].data)
        assertEquals("[DONE]", events[2].data)
    }

    @Test
    fun `handles crlf line endings`() {
        val body = "data: one\r\n\r\ndata: two\r\n\r\n"
        val events = SseParser.parse(body)
        assertEquals(listOf(Event(null, "one"), Event(null, "two")), events)
    }

    @Test
    fun `joins multi-line data`() {
        val body = "data: line1\ndata: line2\n\n"
        val events = SseParser.parse(body)
        assertEquals(1, events.size)
        assertEquals("line1\nline2", events[0].data)
    }

    @Test
    fun `keeps event name and ignores comments`() {
        val body = ": ping\n\nevent: message_start\ndata: {}\n\n"
        val events = SseParser.parse(body)
        assertEquals(listOf(Event("message_start", "{}")), events)
    }

    @Test
    fun `flushes trailing event without blank line`() {
        val events = SseParser.parse("data: tail")
        assertEquals(listOf(Event(null, "tail")), events)
    }

    @Test
    fun `empty body yields no events`() {
        assertEquals(emptyList<Event>(), SseParser.parse(""))
    }
}
