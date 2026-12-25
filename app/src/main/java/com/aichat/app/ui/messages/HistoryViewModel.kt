package com.aichat.app.ui.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.SearchFilter
import com.aichat.app.data.repository.SearchHit
import com.aichat.app.data.repository.SearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val query: String = "",
    val threadIdFilter: String? = null,
    val fromTime: Long? = null,
    val toTime: Long? = null,
    val hits: List<SearchHit> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val message: String? = null,
)

/** 聊天记录全文搜索：参数化 LIKE + 分页，可按会话与日期筛选。 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value) }
        runSearch(reset = true)
    }

    fun setThreadFilter(threadId: String?) {
        _state.update { it.copy(threadIdFilter = threadId) }
        runSearch(reset = true)
    }

    fun setDateRange(fromTime: Long?, toTime: Long?) {
        _state.update { it.copy(fromTime = fromTime, toTime = toTime) }
        runSearch(reset = true)
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || !s.hasMore) return
        runSearch(reset = false)
    }

    fun clearFilters() {
        _state.update { it.copy(threadIdFilter = null, fromTime = null, toTime = null) }
        runSearch(reset = true)
    }

    private fun runSearch(reset: Boolean) {
        searchJob?.cancel()
        val s = _state.value
        val query = s.query
        if (query.isBlank()) {
            _state.update { it.copy(hits = emptyList(), total = 0, hasMore = false, loading = false, message = null) }
            return
        }
        searchJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            val page = runCatching {
                searchRepository.search(
                    rawQuery = query,
                    filter = SearchFilter(s.threadIdFilter, s.fromTime, s.toTime),
                    offset = if (reset) 0 else s.hits.size,
                )
            }.getOrNull()
            if (page == null) {
                _state.update { it.copy(loading = false, message = "搜索失败") }
                return@launch
            }
            _state.update { cur ->
                val merged = if (reset) page.hits else cur.hits + page.hits
                cur.copy(
                    hits = merged,
                    total = page.total,
                    hasMore = page.hasMore,
                    loading = false,
                )
            }
        }
    }
}
