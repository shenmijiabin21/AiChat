package com.aichat.app.domain.search

/** 全文搜索参数归一化与 LIKE 转义（纯逻辑，便于单测）。 */
object SearchQuery {
    const val MIN_QUERY_LENGTH = 1
    const val DEFAULT_PAGE_SIZE = 30

    /** 归一化查询：去首尾空白、压缩连续空格；空串返回 null 表示不搜索。 */
    fun normalize(raw: String): String? {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        return cleaned.takeIf { it.length >= MIN_QUERY_LENGTH }
    }

    /** 把关键词中的 LIKE 通配符转义，配合 SQL 的 ESCAPE '\' 使用。 */
    fun escapeLike(query: String): String = buildString(query.length) {
        query.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '%' -> append("\\%")
                '_' -> append("\\_")
                else -> append(ch)
            }
        }
    }

    /** 从正文中截取命中片段用于列表展示（最多 [maxLength] 字，忽略大小写）。 */
    fun snippet(content: String, query: String, maxLength: Int = 80): String {
        if (content.length <= maxLength) return content
        val index = content.indexOf(query, ignoreCase = true)
        if (index < 0) return content.take(maxLength) + "…"
        val start = (index - maxLength / 3).coerceAtLeast(0)
        val end = (start + maxLength).coerceAtMost(content.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < content.length) "…" else ""
        return prefix + content.substring(start, end) + suffix
    }
}
