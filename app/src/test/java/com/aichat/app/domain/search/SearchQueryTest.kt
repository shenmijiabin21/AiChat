package com.aichat.app.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {

    @Test
    fun `normalize trims and collapses whitespace, blank returns null`() {
        assertEquals("你好 世界", SearchQuery.normalize("  你好   世界  "))
        assertNull(SearchQuery.normalize("   "))
        assertNull(SearchQuery.normalize(""))
    }

    @Test
    fun `escapeLike escapes sql wildcards and backslash`() {
        assertEquals("100\\%\\_\\_\\\\done", SearchQuery.escapeLike("100%__\\done"))
    }

    @Test
    fun `snippet centers on match and adds ellipsis on both sides`() {
        val content = "前面的内容".repeat(20) + "关键词" + "后面的内容".repeat(20)
        val snippet = SearchQuery.snippet(content, "关键词", maxLength = 40)
        assertTrue(snippet.contains("关键词"))
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
        assertTrue(snippet.length <= 42)
    }

    @Test
    fun `snippet returns short content unchanged`() {
        assertEquals("短内容", SearchQuery.snippet("短内容", "内容"))
    }

    @Test
    fun `snippet falls back to prefix when query not found`() {
        val snippet = SearchQuery.snippet("x".repeat(200), "missing", maxLength = 30)
        assertEquals(31, snippet.length)
        assertTrue(snippet.endsWith("…"))
    }
}
