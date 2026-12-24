package com.aichat.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.repository.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 底部导航角标：消息 Tab 显示未读会话总数（免打扰的会话不计）。 */
@HiltViewModel
class AppBadgesViewModel @Inject constructor(
    chatRepository: ChatRepository,
) : ViewModel() {
    val unreadConversations: StateFlow<Int> = chatRepository.threads
        .map { threads -> threads.count { it.unreadCount > 0 && !it.muted } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
}
