package com.aichat.app.ui.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.local.BackupResult
import com.aichat.app.data.repository.BackupRepository
import com.aichat.app.domain.export.BackupCrypto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64
import javax.inject.Inject

@HiltViewModel
class MeViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** 等待输入密码的待处理加密备份（导入时）。 */
    private val _pendingEncrypted = MutableStateFlow<String?>(null)
    val pendingEncrypted: StateFlow<String?> = _pendingEncrypted.asStateFlow()

    suspend fun exportJson(): String? = runCatching { backupRepository.exportJson() }.getOrNull()

    suspend fun exportZip(): ByteArray? = runCatching { backupRepository.exportZip(includeMedia = true) }.getOrNull()

    /** 导出带密码加密的备份（AICHAT-ENC1 文本容器，内含 ZIP 数据 + 媒体）。 */
    suspend fun exportEncryptedZip(password: String): String? {
        if (password.length < 6) {
            _message.value = "密码至少 6 位"
            return null
        }
        val zip = runCatching { backupRepository.exportZip(includeMedia = true) }.getOrNull() ?: return null
        return runCatching {
            withContext(Dispatchers.Default) { BackupCrypto.encrypt(zip, password) }
        }.getOrNull()
    }

    fun importBytes(bytes: ByteArray) {
        viewModelScope.launch {
            if (_busy.value) return@launch
            val head = runCatching { bytes.copyOfRange(0, minOf(bytes.size, 64)).toString(Charsets.UTF_8) }.getOrDefault("")
            if (BackupCrypto.isEncrypted(head)) {
                // 加密备份：先向用户索要密码，不在此刻尝试导入。
                _pendingEncrypted.value = bytes.toString(Charsets.UTF_8)
                return@launch
            }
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

    /** 用户输入密码后解密并导入。 */
    fun decryptAndImport(password: String) {
        val container = _pendingEncrypted.value ?: return
        viewModelScope.launch {
            if (_busy.value) return@launch
            _busy.value = true
            _message.value = null
            val decrypted = withContext(Dispatchers.Default) {
                when (val r = BackupCrypto.decrypt(container, password)) {
                    is BackupCrypto.Result.Success -> r.bytes
                    is BackupCrypto.Result.Failure -> null
                }
            }
            if (decrypted == null) {
                _busy.value = false
                _message.value = "解密失败：密码错误或备份损坏"
                _pendingEncrypted.value = null
                return@launch
            }
            _pendingEncrypted.value = null
            val result = runCatching { backupRepository.importBytes(decrypted) }.getOrNull()
            _busy.value = false
            _message.value = when (result) {
                is BackupResult.Success -> buildSuccessMessage(result)
                is BackupResult.Failure -> result.message
                null -> "导入失败：无法读取文件"
            }
        }
    }

    fun cancelDecrypt() {
        _pendingEncrypted.value = null
        _message.value = "已取消导入加密备份"
    }

    fun importJson(raw: String) = importBytes(raw.toByteArray(Charsets.UTF_8))

    private fun buildSuccessMessage(result: BackupResult.Success): String {
        val s = result.stats
        val base = "导入完成：好友 ${s.friends}、会话 ${s.threads}、消息 ${s.messages}、记忆 ${s.memories}、渠道 ${s.providers}" +
            (if (s.mediaFiles > 0) "、媒体 ${s.mediaFiles} 个" else "") +
            (if (s.models > 0) "、3D 形象 ${s.models} 个" else "") +
            "。渠道 API Key 需要重新填写。"
        val warn = if (s.warnings.isEmpty()) "" else " 提示：${s.warnings.joinToString("；")}。"
        return base + warn
    }

    fun setMessage(value: String?) { _message.value = value }
}
