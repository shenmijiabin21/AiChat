package com.aichat.app.data.repository

import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageSearchRow
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.domain.search.SearchQuery
import javax.inject.Inject
import javax.inject.Singleton

data class SearchFilter(
    val threadId: String? = null,
    val fromTime: Long? = null,
    val toTime: Long? = null,
)

data class SearchHit(
    val messageId: String,
    val threadId: String,
    val threadTitle: String?,
    val senderType: String,
    val snippet: String,
    val createdAt: Long,
)

data class SearchPage(
    val hits: List<SearchHit>,
    val total: Int,
    val offset: Int,
    val limit: Int,
    val hasMore: Boolean,
)

/**
 * 消息级全文搜索（参数化 LIKE + 分页，不引入 FTS）：
 * 覆盖消息正文与推理内容；支持按会话与时间范围筛选；只返回活跃版本消息。
 */
@Singleton
class SearchRepository @Inject constructor(
    private val messageDao: MessageDao,
    private val threadDao: ThreadDao,
) {
    suspend fun search(
        rawQuery: String,
        filter: SearchFilter = SearchFilter(),
        limit: Int = SearchQuery.DEFAULT_PAGE_SIZE,
        offset: Int = 0,
    ): SearchPage {
        val query = SearchQuery.normalize(rawQuery)
            ?: return SearchPage(emptyList(), 0, offset, limit, false)
        val escaped = SearchQuery.escapeLike(query)
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val rows = messageDao.search(query, escaped, filter.threadId, filter.fromTime, filter.toTime, safeLimit, safeOffset)
        val total = messageDao.searchCount(escaped, filter.threadId, filter.fromTime, filter.toTime)
        val titleCache = HashMap<String, String?>()
        val hits = rows.map { row -> row.toHit(query, titleCache) }
        return SearchPage(hits = hits, total = total, offset = safeOffset, limit = safeLimit, hasMore = safeOffset + hits.size < total)
    }

    private suspend fun MessageSearchRow.toHit(query: String, titleCache: MutableMap<String, String?>): SearchHit {
        val title = titleCache.getOrPut(threadId) {
            threadDao.findById(threadId)?.let { it.title?.takeIf { t -> t.isNotBlank() } }
        }
        val snippet = SearchQuery.snippet(snippet.ifBlank { "" }, query)
        return SearchHit(
            messageId = id,
            threadId = threadId,
            threadTitle = title,
            senderType = senderType,
            snippet = snippet.ifBlank { SearchQuery.snippet("", query) },
            createdAt = createdAt,
        )
    }
}
