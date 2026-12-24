package com.aichat.app.domain.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryParserTest {

    @Test
    fun `strips bullet prefixes and quotes`() {
        val raw = "- 用户喜欢 Python\n* 用户住在杭州\n• \"用户养了一只猫\""
        assertEquals(listOf("用户喜欢 Python", "用户住在杭州", "用户养了一只猫"), MemoryParser.parse(raw))
    }

    @Test
    fun `filters none marker and blanks`() {
        val raw = "无\n\n- 用户是学生\n无。"
        assertEquals(listOf("用户是学生"), MemoryParser.parse(raw))
    }

    @Test
    fun `deduplicates and caps at six`() {
        val raw = (1..10).joinToString("\n") { "- 记忆 $it\n- 记忆 $it" }
        val result = MemoryParser.parse(raw)
        assertEquals(6, result.size)
        assertEquals(result.distinct(), result)
    }

    @Test
    fun `empty input yields empty list`() {
        assertTrue(MemoryParser.parse("").isEmpty())
        assertTrue(MemoryParser.parse("   \n  ").isEmpty())
    }
}
