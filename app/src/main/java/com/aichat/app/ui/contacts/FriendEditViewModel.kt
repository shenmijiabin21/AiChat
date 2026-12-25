package com.aichat.app.ui.contacts

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.avatar.AvatarStore
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.ProviderRepository
import com.aichat.app.domain.model.ProviderConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FriendEditUiState(
    val isNew: Boolean = true,
    val friendId: String? = null,
    val name: String = "",
    val avatar: String = "🙂",
    val signature: String = "",
    val systemPrompt: String = "",
    val greeting: String = "",
    val temperatureText: String = "",
    val topPText: String = "",
    val maxTokensText: String = "",
    val providerId: String? = null,
    val model: String = "",
    /** 可视化人设字段（由 PromptBuilder 组合）。 */
    val callUser: String = "",
    val callSelf: String = "",
    val speakingStyle: String = "",
    val replyLength: String = "",
    val backgroundStory: String = "",
    /** 角色专属声音：语言、音色、语速、自动朗读。 */
    val ttsLanguage: String = "",
    val ttsVoice: String = "",
    val ttsRateText: String = "",
    val autoRead: Boolean = false,
    val providers: List<ProviderConfig> = emptyList(),
    val isImportingAvatar: Boolean = false,
    val errorMessage: String? = null,
    val saved: Boolean = false,
    /** 导出的好友配置 JSON（用于分享/保存）。 */
    val exportedConfig: String? = null,
) {
    val hasImageAvatar: Boolean get() = AvatarRefs.isImageRef(avatar)
}

@HiltViewModel
class FriendEditViewModel @Inject constructor(
    private val friendRepository: FriendRepository,
    private val providerRepository: ProviderRepository,
    private val avatarStore: AvatarStore,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val friendId: String? = savedStateHandle.get<String>("id")?.takeIf { it.isNotBlank() && it != "null" }

    private val _state = MutableStateFlow(FriendEditUiState(isNew = friendId == null, friendId = friendId))
    val state: StateFlow<FriendEditUiState> = _state.asStateFlow()

    /** 加载好友时记录的原始头像；保存时若已更换则清理旧文件。 */
    private var originalAvatar: String? = null

    init {
        viewModelScope.launch {
            providerRepository.providers.collect { list ->
                _state.update { it.copy(providers = list) }
            }
        }
        if (friendId != null) viewModelScope.launch {
            val friend = friendRepository.get(friendId)
            if (friend != null) {
                originalAvatar = friend.avatar
                _state.update {
                    it.copy(
                        name = friend.name,
                        avatar = friend.avatar,
                        signature = friend.signature,
                        systemPrompt = friend.systemPrompt,
                        greeting = friend.greeting,
                        temperatureText = friend.temperature?.toString().orEmpty(),
                        topPText = friend.topP?.toString().orEmpty(),
                        maxTokensText = friend.maxTokens?.toString().orEmpty(),
                        providerId = friend.providerId,
                        model = friend.model.orEmpty(),
                        callUser = friend.callUser.orEmpty(),
                        callSelf = friend.callSelf.orEmpty(),
                        speakingStyle = friend.speakingStyle.orEmpty(),
                        replyLength = friend.replyLength.orEmpty(),
                        backgroundStory = friend.backgroundStory.orEmpty(),
                        ttsLanguage = friend.ttsLanguage.orEmpty(),
                        ttsVoice = friend.ttsVoice.orEmpty(),
                        ttsRateText = friend.ttsRate?.toString().orEmpty(),
                        autoRead = friend.autoRead,
                    )
                }
            }
        }
    }

    fun onNameChange(v: String) = _state.update { it.copy(name = v) }
    fun onAvatarChange(v: String) = _state.update { it.copy(avatar = v) }
    fun onSignatureChange(v: String) = _state.update { it.copy(signature = v) }
    fun onSystemPromptChange(v: String) = _state.update { it.copy(systemPrompt = v) }
    fun onGreetingChange(v: String) = _state.update { it.copy(greeting = v) }
    fun onTemperatureChange(v: String) = _state.update { it.copy(temperatureText = v) }
    fun onTopPChange(v: String) = _state.update { it.copy(topPText = v) }
    fun onMaxTokensChange(v: String) = _state.update { it.copy(maxTokensText = v) }
    fun onProviderChange(id: String?) = _state.update { it.copy(providerId = id, model = "") }
    fun onModelChange(v: String) = _state.update { it.copy(model = v) }
    fun onCallUserChange(v: String) = _state.update { it.copy(callUser = v) }
    fun onCallSelfChange(v: String) = _state.update { it.copy(callSelf = v) }
    fun onSpeakingStyleChange(v: String) = _state.update { it.copy(speakingStyle = v) }
    fun onReplyLengthChange(v: String) = _state.update { it.copy(replyLength = v) }
    fun onBackgroundStoryChange(v: String) = _state.update { it.copy(backgroundStory = v) }
    fun onTtsLanguageChange(v: String) = _state.update { it.copy(ttsLanguage = v) }
    fun onTtsVoiceChange(v: String) = _state.update { it.copy(ttsVoice = v) }
    fun onTtsRateChange(v: String) = _state.update { it.copy(ttsRateText = v) }
    fun onAutoReadChange(v: Boolean) = _state.update { it.copy(autoRead = v) }

    /** 从相册选图后调用：解码压缩并保存到私有目录。 */
    fun onImagePicked(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isImportingAvatar = true, errorMessage = null) }
            val ref = avatarStore.saveFromUri(uri)
            _state.update {
                if (ref != null) it.copy(avatar = ref, isImportingAvatar = false)
                else it.copy(isImportingAvatar = false, errorMessage = "无法读取所选图片")
            }
        }
    }

    /** 恢复为文字头像。 */
    fun removeImageAvatar() = _state.update { it.copy(avatar = "🙂") }

    fun save() {
        val s = _state.value
        if (s.name.isBlank()) {
            _state.update { it.copy(errorMessage = "请填写昵称") }
            return
        }
        val temperature = s.temperatureText.toFloatOrNull()
        val topP = s.topPText.toFloatOrNull()
        val maxTokens = s.maxTokensText.toIntOrNull()
        viewModelScope.launch {
            runCatching {
                friendRepository.save(
                    id = s.friendId,
                    name = s.name,
                    avatar = s.avatar,
                    signature = s.signature,
                    systemPrompt = s.systemPrompt,
                    greeting = s.greeting,
                    temperature = temperature,
                    topP = topP,
                    maxTokens = maxTokens,
                    providerId = s.providerId,
                    model = s.model.ifBlank { null },
                    callUser = s.callUser,
                    callSelf = s.callSelf,
                    speakingStyle = s.speakingStyle,
                    replyLength = s.replyLength,
                    backgroundStory = s.backgroundStory,
                    ttsLanguage = s.ttsLanguage,
                    ttsVoice = s.ttsVoice,
                    ttsRate = s.ttsRateText.toFloatOrNull()?.coerceIn(0.5f, 2.0f),
                    autoRead = s.autoRead,
                )
            }.onSuccess {
                // 旧图片头像已不再被引用时删除，避免残留文件。
                val old = originalAvatar
                if (old != null && old != s.avatar) avatarStore.delete(old)
                _state.update { it.copy(saved = true, errorMessage = null) }
            }.onFailure { error -> _state.update { it.copy(errorMessage = error.message ?: "保存失败") } }
        }
    }

    /** 导出当前好友配置（不含 Key / 聊天 / 记忆）。 */
    fun exportConfig() {
        val id = _state.value.friendId ?: return
        viewModelScope.launch {
            val json = friendRepository.exportConfig(id)
            if (json == null) _state.update { it.copy(errorMessage = "导出失败") }
            else _state.update { it.copy(exportedConfig = json, errorMessage = null) }
        }
    }

    fun consumeExportedConfig() = _state.update { it.copy(exportedConfig = null) }

    /** 克隆当前好友（仅编辑模式可用），返回新好友 id 用于跳转。 */
    fun clone(onCloned: (String) -> Unit) {
        val id = _state.value.friendId ?: return
        viewModelScope.launch {
            val copy = friendRepository.clone(id)
            if (copy == null) _state.update { it.copy(errorMessage = "克隆失败") }
            else onCloned(copy.id)
        }
    }
}
