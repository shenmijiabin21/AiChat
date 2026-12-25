package com.aichat.app.ui.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.domain.model.Friend
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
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

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun consumeMessage() { _message.value = null }

    suspend fun threadIdFor(friendId: String): String? = threadDao.findPrivateByFriend(friendId)?.id

    fun delete(friendId: String) = viewModelScope.launch { repository.delete(friendId) }

    /** 导入好友配置 JSON：创建新好友，不改动已有好友。 */
    fun importConfig(raw: String) = viewModelScope.launch {
        val imported = repository.importConfig(raw)
        _message.value = if (imported != null) "已导入好友「${imported.name}」" else "导入失败：配置格式不正确"
    }

    /** 克隆好友；新好友会立即出现在列表中。 */
    fun clone(friendId: String) = viewModelScope.launch {
        val copy = repository.clone(friendId)
        _message.value = if (copy != null) "已克隆「${copy.name}」" else "克隆失败"
    }
}
