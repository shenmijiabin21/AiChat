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

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    suspend fun exportJson(): String? = runCatching { backupRepository.exportJson() }.getOrNull()

    suspend fun exportZip(): ByteArray? = runCatching { backupRepository.exportZip(includeMedia = true) }.getOrNull()

    fun importBytes(bytes: ByteArray) {
        viewModelScope.launch {
            if (_busy.value) return@launch
            _busy.value = true
            _message.value = null
            val result = runCatching { backupRepository.importBytes(bytes) }.getOrNull()
            _busy.value = false
            _message.value = when (result) {
                is BackupResult.Success -> buildSuccessMessage(result)
                is BackupResult.Failure -> result.message
                null -> "导入失败：无法读取文件"
            }
        }
    }

    fun importJson(raw: String) = importBytes(raw.toByteArray(Charsets.UTF_8))

    private fun buildSuccessMessage(result: BackupResult.Success): String {
        val s = result.stats
        val base = "导入完成：好友 ${s.friends}、会话 ${s.threads}、消息 ${s.messages}、记忆 ${s.memories}、渠道 ${s.providers}" +
            (if (s.mediaFiles > 0) "、媒体 ${s.mediaFiles} 个" else "") +
            "。渠道 API Key 需要重新填写。"
        val warn = if (s.warnings.isEmpty()) "" else " 提示：${s.warnings.joinToString("；")}。"
        return base + warn
    }

    fun setMessage(value: String?) { _message.value = value }
}
