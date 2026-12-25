package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.domain.model.ModelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRecallTest {

    private fun memory(
        id: String,
        content: String,
        importance: Int = 3,
        enabled: Boolean = true,
        lastUsedAt: Long? = null,
        useCount: Int = 0,
        updatedAt: Long = 1,
    ) = MemoryEntity(
        id = id, friendId = "f1", content = content, source = "MANUAL", enabled = enabled,
        createdAt = 1, updatedAt = updatedAt, importance = importance, lastUsedAt = lastUsedAt, useCount = useCount,
    )

    @Test
    fun `disabled and blank memories are never recalled`() {
        val list = listOf(
            memory("a", "用户喜欢猫", enabled = false),
            memory("b", "   "),
            memory("c", "用户是程序员"),
        )
        val chosen = MemoryRecall.select(list, "写代码")
        assertEquals(listOf("c"), chosen.map { it.id })
    }

    @Test
    fun `keyword match outranks unrelated memories of equal importance`() {
        val list = listOf(
            memory("travel", "用户去年去了云南旅行"),
            memory("code", "用户是后端程序员，常用 Kotlin"),
        )
        val chosen = MemoryRecall.select(list, "帮我看看这段 Kotlin 代码")
        assertEquals("code", chosen.first().id)
    }

    @Test
    fun `higher importance and recently used memories rank higher without keywords`() {
        val now = 1_000_000_000_000L
        val list = listOf(
            memory("low", "普通事实A", importance = 1),
            memory("high", "重要事实B", importance = 5),
            memory("recent", "最近用过的事实C", importance = 3, lastUsedAt = now, useCount = 5),
        )
        val chosen = MemoryRecall.select(list, "随便聊聊", now = now)
        assertEquals(setOf("high", "recent"), chosen.take(2).map { it.id }.toSet())
    }

    @Test
    fun `respects max item count and token budget`() {
        val many = (1..30).map { memory("m$it", "记忆内容第${it}条".repeat(10)) }
        val chosen = MemoryRecall.select(many, "记忆", maxItems = 5, budgetTokens = 200)
        assertTrue(chosen.size <= 5)
        val total = chosen.sumOf { TokenEstimator.estimate(it.content) + TokenEstimator.MESSAGE_OVERHEAD }
        assertTrue(total <= 200 + 40)
    }

    @Test
    fun `empty query still returns important memories up to budget`() {
        val chosen = MemoryRecall.select(listOf(memory("a", "事实A", importance = 5)), "", maxItems = 3, budgetTokens = 100)
        assertEquals(listOf("a"), chosen.map { it.id })
    }

    @Test
    fun `dedupe removes duplicate content ignoring case and whitespace`() {
        val list = listOf(
            memory("a", "用户喜欢猫"),
            memory("b", " 用户喜欢猫 "),
            memory("c", "User likes Kotlin"),
            memory("d", "user likes kotlin"),
        )
        val deduped = MemoryRecall.dedupe(list)
        assertEquals(listOf("a", "c"), deduped.map { it.id })
    }

    @Test
    fun `model config budget subtracts output reservation and safety margin`() {
        val config = ModelConfig(providerId = "p", modelId = "m", contextWindow = 128_000, maxOutputTokens = 8_192)
        assertEquals(128_000 - 8_192 - ModelConfig.SAFETY_MARGIN, ModelConfig.requestBudget(config))
    }

    @Test
    fun `unknown model config uses conservative budget with floor`() {
        assertEquals(8192 - 2048 - ModelConfig.SAFETY_MARGIN, ModelConfig.requestBudget(null))
        val tiny = ModelConfig(providerId = "p", modelId = "m", contextWindow = 1000, maxOutputTokens = 900)
        assertEquals(ModelConfig.MIN_BUDGET, ModelConfig.requestBudget(tiny))
        assertFalse(ModelConfig.requestBudget(tiny) <= 0)
    }
}
