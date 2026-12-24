package com.aichat.app.domain.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `plain text becomes paragraph`() {
        val blocks = MarkdownParser.parse("hello world")
        assertEquals(listOf(MarkdownBlock.Paragraph("hello world")), blocks)
    }

    @Test
    fun `fenced code block captures language and code`() {
        val source = "before\n```kotlin\nfun main() {\n    println(1)\n}\n```\nafter"
        val blocks = MarkdownParser.parse(source)
        assertEquals(3, blocks.size)
        assertEquals(MarkdownBlock.Paragraph("before"), blocks[0])
        assertEquals(
            MarkdownBlock.CodeBlock("kotlin", "fun main() {\n    println(1)\n}"),
            blocks[1],
        )
        assertEquals(MarkdownBlock.Paragraph("after"), blocks[2])
    }

    @Test
    fun `unclosed code fence still yields code block`() {
        val blocks = MarkdownParser.parse("```\nline1\nline2")
        assertEquals(listOf(MarkdownBlock.CodeBlock(null, "line1\nline2")), blocks)
    }

    @Test
    fun `headings bullets and quotes`() {
        val source = "# Title\n- item a\n- item b\n> quoted"
        val blocks = MarkdownParser.parse(source)
        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "Title"),
                MarkdownBlock.BulletItem("item a"),
                MarkdownBlock.BulletItem("item b"),
                MarkdownBlock.Quote("quoted"),
            ),
            blocks,
        )
    }

    @Test
    fun `multiple paragraphs split by blank lines`() {
        val blocks = MarkdownParser.parse("p1\np1b\n\np2")
        assertEquals(2, blocks.size)
        assertEquals("p1\np1b", (blocks[0] as MarkdownBlock.Paragraph).text)
        assertEquals("p2", (blocks[1] as MarkdownBlock.Paragraph).text)
    }

    @Test
    fun `handles crlf`() {
        val blocks = MarkdownParser.parse("a\r\nb\r\n\r\nc")
        assertTrue(blocks.size == 2)
        assertEquals("a\nb", (blocks[0] as MarkdownBlock.Paragraph).text)
    }
}
