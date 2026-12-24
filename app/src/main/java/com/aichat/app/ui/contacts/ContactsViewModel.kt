package com.aichat.app.ui.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.domain.model.Friend
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val repository: FriendRepository,
    private val friendDao: FriendDao,
    private val threadDao: ThreadDao,
) : ViewModel() {

    val friends: StateFlow<List<Friend>> = repository.friends
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun threadIdFor(friendId: String): String? = threadDao.findPrivateByFriend(friendId)?.id

    fun delete(friendId: String) = viewModelScope.launch { repository.delete(friendId) }
}
