package com.aichat.app.ui.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.BackupResult
import com.aichat.app.data.repository.BackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MeViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    suspend fun exportJson(): String? = runCatching { backupRepository.exportJson() }.getOrNull()

    fun importJson(raw: String) {
        viewModelScope.launch {
            _message.value = when (val result = backupRepository.importJson(raw)) {
                is BackupResult.Success -> "导入完成：好友 ${result.stats.friends}、会话 ${result.stats.threads}、消息 ${result.stats.messages}、记忆 ${result.stats.memories}、渠道 ${result.stats.providers}。渠道 API Key 需要重新填写。"
                is BackupResult.Failure -> result.message
            }
        }
    }

    fun setMessage(value: String?) { _message.value = value }
}
