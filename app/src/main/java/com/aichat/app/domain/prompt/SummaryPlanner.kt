package com.aichat.app.domain.prompt

/**
 * 决定哪些消息需要送进摘要：
 * - 只看压缩游标之后的消息（游标之前的已经压进 summary）；
 * - 最近 KEEP_RECENT_MESSAGES 条必须保留在原文上下文里，不压缩；
 * - 剩余不足 MIN_BATCH 条时不触发，避免每次只压一两条就调用模型。
 */
object SummaryPlanner {
    const val KEEP_RECENT_MESSAGES = 10
    const val MIN_BATCH = 6

    fun <T> pending(
        history: List<T>,
        cursorId: String?,
        idOf: (T) -> String,
    ): List<T> {
        val startIndex = if (cursorId == null) 0 else history.indexOfFirst { idOf(it) == cursorId } + 1
        if (startIndex >= history.size) return emptyList()
        val older = history.subList(startIndex, history.size).dropLast(KEEP_RECENT_MESSAGES)
        return if (older.size < MIN_BATCH) emptyList() else older
    }
}
