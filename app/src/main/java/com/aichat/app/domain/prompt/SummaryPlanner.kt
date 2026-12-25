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
        val startIndex = indexAfterCursor(history, cursorId, idOf)
        if (startIndex >= history.size) return emptyList()
        val older = history.subList(startIndex, history.size).dropLast(KEEP_RECENT_MESSAGES)
        return if (older.size < MIN_BATCH) emptyList() else older
    }

    /**
     * 游标有效性：
     * - cursorId 为 null：尚未压缩过，有效；
     * - cursorId 在新历史中找不到（旧消息被删/编辑重建）：游标失效，摘要必须作废重建。
     */
    fun <T> isCursorValid(history: List<T>, cursorId: String?, idOf: (T) -> String): Boolean {
        if (cursorId == null) return true
        return history.any { idOf(it) == cursorId }
    }

    /**
     * 游标之后的消息起点。游标丢失（不在历史中）时从头开始处理，
     * 调用方在此之前应已作废陈旧摘要，避免新旧事实拼接。
     */
    fun <T> indexAfterCursor(history: List<T>, cursorId: String?, idOf: (T) -> String): Int {
        if (cursorId == null) return 0
        val index = history.indexOfFirst { idOf(it) == cursorId }
        return if (index < 0) 0 else index + 1
    }

    /**
     * 摘要只应包含游标之后的原始有效历史：返回游标之后且允许进入上下文的消息。
     * 游标失效时返回全部有效消息（配合作废旧摘要重建）。
     */
    fun <T> afterCursor(
        history: List<T>,
        cursorId: String?,
        idOf: (T) -> String,
    ): List<T> {
        if (cursorId != null && history.none { idOf(it) == cursorId }) return history
        return history.drop(indexAfterCursor(history, cursorId, idOf))
    }
}
