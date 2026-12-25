package com.aichat.app.domain.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryPlannerTest {

    private data class Msg(val id: String)

    private fun history(count: Int): List<Msg> = (1..count).map { Msg("m$it") }

    @Test
    fun `no cursor compresses older messages and keeps recent ten`() {
        val result = SummaryPlanner.pending(history(20), cursorId = null) { it.id }
        assertEquals((1..10).map { "m$it" }, result.map { it.id })
    }

    @Test
    fun `cursor skips already compressed messages`() {
        val result = SummaryPlanner.pending(history(20), cursorId = "m10") { it.id }
        // 20 - 10(最近) = 只压 m11..m20? 不，最近 10 条是 m11..m20，所以没有可压的
        assertTrue(result.isEmpty())
    }

    @Test
    fun `cursor with new messages compresses only the delta`() {
        val result = SummaryPlanner.pending(history(30), cursorId = "m10") { it.id }
        assertEquals((11..20).map { "m$it" }, result.map { it.id })
    }

    @Test
    fun `small delta below minimum batch is not compressed`() {
        // 游标 m10，共 26 条：m11..m26 去掉最近 10 条 = m11..m16（6 条，刚好够）；共 25 条只有 5 条，不够
        assertTrue(SummaryPlanner.pending(history(25), cursorId = "m10") { it.id }.isEmpty())
        assertEquals((11..16).map { "m$it" }, SummaryPlanner.pending(history(26), cursorId = "m10") { it.id }.map { it.id })
    }

    @Test
    fun `short history yields nothing`() {
        assertTrue(SummaryPlanner.pending(history(10), cursorId = null) { it.id }.isEmpty())
        assertTrue(SummaryPlanner.pending(emptyList<Msg>(), cursorId = null) { it.id }.isEmpty())
    }

    @Test
    fun `unknown cursor starts from beginning and is reported invalid`() {
        val result = SummaryPlanner.pending(history(20), cursorId = "not-found") { it.id }
        assertEquals((1..10).map { "m$it" }, result.map { it.id })
        assertTrue(!SummaryPlanner.isCursorValid(history(20), "not-found") { it.id })
        assertTrue(SummaryPlanner.isCursorValid(history(20), "m10") { it.id })
        assertTrue(SummaryPlanner.isCursorValid(history(20), null) { it.id })
    }

    @Test
    fun `afterCursor drops summarized messages and falls back to all when cursor missing`() {
        val list = history(5)
        assertEquals(listOf("m4", "m5"), SummaryPlanner.afterCursor(list, "m3") { it.id }.map { it.id })
        assertEquals(listOf("m1", "m2", "m3", "m4", "m5"), SummaryPlanner.afterCursor(list, "gone") { it.id }.map { it.id })
        assertEquals(list.map { it.id }, SummaryPlanner.afterCursor(list, null) { it.id }.map { it.id })
    }
}
