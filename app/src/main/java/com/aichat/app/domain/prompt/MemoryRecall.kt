package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MemoryEntity

data class RecalledMemory(
    val memory: MemoryEntity,
    val score: Double,
)

/**
 * 长期记忆召回（不引入向量库）：
 * 以当前用户输入的关键词/字符重叠匹配 + 重要度 + 最近使用加权排序，
 * 再按条数与 Token 预算截断，避免一次把全部启用记忆塞进 system 提示。
 */
object MemoryRecall {
    const val MAX_MEMORIES = 12
    const val DEFAULT_BUDGET_TOKENS = 600

    private val CJK_RUN = Regex("[\\u4e00-\\u9fff]+")
    private val LATIN_WORD = Regex("[a-zA-Z0-9_]+")

    fun select(
        memories: List<MemoryEntity>,
        query: String,
        maxItems: Int = MAX_MEMORIES,
        budgetTokens: Int = DEFAULT_BUDGET_TOKENS,
        now: Long = System.currentTimeMillis(),
    ): List<MemoryEntity> {
        val enabled = memories.filter { it.enabled && it.content.isNotBlank() }
        if (enabled.isEmpty()) return emptyList()
        val queryTerms = terms(query)
        val scored = enabled.map { memory ->
            val overlap = overlapScore(memory.content, queryTerms)
            val importance = memory.importance.coerceIn(1, 5) / 5.0
            val recency = recencyBoost(memory.lastUsedAt, now)
            val useBoost = log2(memory.useCount + 1.0) / 10.0
            RecalledMemory(memory, overlap * 3.0 + importance + recency + useBoost)
        }.sortedWith(
            compareByDescending<RecalledMemory> { it.score }
                .thenByDescending { it.memory.importance }
                .thenByDescending { it.memory.updatedAt }
        )

        var remaining = budgetTokens
        val chosen = mutableListOf<MemoryEntity>()
        for (item in scored) {
            if (chosen.size >= maxItems.coerceAtLeast(1)) break
            val cost = TokenEstimator.estimate(item.memory.content) + TokenEstimator.MESSAGE_OVERHEAD
            if (chosen.isNotEmpty() && cost > remaining) continue
            chosen += item.memory
            remaining -= cost
        }
        return chosen
    }

    /** 召回时去掉重复内容（忽略首尾空白与大小写），保留排序在前的。 */
    fun dedupe(memories: List<MemoryEntity>): List<MemoryEntity> {
        val seen = HashSet<String>()
        return memories.filter { seen.add(it.content.trim().lowercase()) }
    }

    private fun terms(text: String): Set<String> {
        val result = HashSet<String>()
        CJK_RUN.findAll(text).forEach { match ->
            val run = match.value
            if (run.length <= 2) {
                result += run
            } else {
                for (i in 0 until run.length - 1) result += run.substring(i, i + 2)
                result += run
            }
        }
        LATIN_WORD.findAll(text).forEach { match ->
            if (match.value.length >= 2) result += match.value.lowercase()
        }
        return result
    }

    private fun overlapScore(content: String, queryTerms: Set<String>): Double {
        if (queryTerms.isEmpty()) return 0.0
        val lower = content.lowercase()
        var hits = 0
        queryTerms.forEach { term -> if (lower.contains(term)) hits++ }
        return hits.toDouble() / queryTerms.size
    }

    private fun recencyBoost(lastUsedAt: Long?, now: Long): Double {
        if (lastUsedAt == null) return 0.0
        val ageDays = ((now - lastUsedAt).coerceAtLeast(0L)) / 86_400_000.0
        return (1.0 / (1.0 + ageDays / 7.0)) * 0.5
    }

    private fun log2(value: Double): Double = kotlin.math.ln(value) / kotlin.math.ln(2.0)
}
