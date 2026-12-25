package com.aichat.app.ui.contacts

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.avatar.AvatarStore
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.ProviderRepository
import com.aichat.app.data.repository.RoleCapabilityRepository
import com.aichat.app.domain.model.ProviderConfig
import com.aichat.app.domain.model.TutorConfig
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.RoleCapabilityPolicy
import com.aichat.app.domain.role.RoleCapabilityRegistry
import com.aichat.app.domain.role.RoleConfigCodec
import com.aichat.app.domain.role.RoleTemplate
import com.aichat.app.domain.role.RoleTemplateRegistry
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
    /** 角色模板来源（仅显示/初始参考，不约束能力）。 */
    val templateId: String? = null,
    /** 当前勾选启用的能力 ID（只含已实现能力；始终启用能力不在其中）。 */
    val enabledCapabilities: Set<String> = emptySet(),
    /** 辅导老师教学配置（保存在 study.explain 的 configJson）。 */
    val tutorSubject: String = "",
    val tutorDifficulty: String = TutorConfig.DIFFICULTY_OPTIONS[1],
    val tutorHeuristic: Boolean = true,
    val tutorQuizCount: Int = 3,
    val tutorPreferQuestions: Boolean = true,
    val tutorLanguage: String = "",
    /** 贴心朋友问候提示（保存在 companion.greeting 的 configJson）。 */
    val greetingPromptInput: String = "",
    val greetingPrompts: List<String> = emptyList(),
    val providers: List<ProviderConfig> = emptyList(),
    val isImportingAvatar: Boolean = false,
    val errorMessage: String? = null,
    val saved: Boolean = false,
    /** 导出的好友配置 JSON（用于分享/保存）。 */
    val exportedConfig: String? = null,
) {
    val hasImageAvatar: Boolean get() = AvatarRefs.isImageRef(avatar)

    val templates: List<RoleTemplate> get() = RoleTemplateRegistry.templates

    /** 可开关的能力（已实现、非始终启用）。 */
    val toggleableCapabilities get() = RoleCapabilityRegistry.available.filter { !it.alwaysEnabled }

    /** 规划中、尚未实现的能力（只展示，不提供开关）。 */
    val plannedCapabilities get() = RoleCapabilityRegistry.planned

    val templateTitle: String? get() = RoleTemplateRegistry.titleOf(templateId)
}

@HiltViewModel
class FriendEditViewModel @Inject constructor(
    private val friendRepository: FriendRepository,
    private val providerRepository: ProviderRepository,
    private val capabilityRepository: RoleCapabilityRepository,
    private val avatarStore: AvatarStore,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val friendId: String? = savedStateHandle.get<String>("id")?.takeIf { it.isNotBlank() && it != "null" }

    private val _state = MutableStateFlow(
        FriendEditUiState(
            isNew = friendId == null,
            friendId = friendId,
            // 新建好友默认通用模板：只启用已实现能力（聊天 + 长期记忆）。
            enabledCapabilities = RoleCapabilityRegistry.defaultEnabledForTemplate(if (friendId == null) GENERAL_TEMPLATE else null)
                .filterNot { it in RoleCapabilityRegistry.alwaysEnabledIds() }
                .toSet(),
        )
    )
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
                val enabled = capabilityRepository.enabledFor(friendId)
                    .filterNot { it in RoleCapabilityRegistry.alwaysEnabledIds() }
                    .toSet()
                val tutor = RoleConfigCodec.decodeTutor(capabilityRepository.configJson(friendId, CapabilityIds.STUDY_EXPLAIN))
                    ?: TutorConfig()
                val greetingPrompts = RoleConfigCodec.decodeGreeting(
                    capabilityRepository.configJson(friendId, CapabilityIds.COMPANION_GREETING)
                ).prompts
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
                        templateId = friend.templateId,
                        enabledCapabilities = enabled,
                        tutorSubject = tutor.subject,
                        tutorDifficulty = tutor.difficulty,
                        tutorHeuristic = tutor.heuristic,
                        tutorQuizCount = tutor.quizCount,
                        tutorPreferQuestions = tutor.preferQuestionsOverAnswers,
                        tutorLanguage = tutor.language,
                        greetingPrompts = greetingPrompts,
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

    /**
     * 选择角色模板（仅新建时可应用）：填入建议人设与初始能力，用户仍可任意修改。
     * 不覆盖已有好友。
     */
    fun applyTemplate(templateId: String) {
        val template = RoleTemplateRegistry.find(templateId) ?: return
        val defaults = RoleCapabilityRegistry.defaultEnabledForTemplate(templateId)
            .filterNot { it in RoleCapabilityRegistry.alwaysEnabledIds() }
            .toSet()
        _state.update { s ->
            if (!s.isNew) return@update s
            s.copy(
                templateId = template.id,
                avatar = template.avatar,
                name = template.suggestedName.ifBlank { s.name },
                signature = template.signature,
                systemPrompt = template.systemPrompt,
                greeting = template.greeting,
                callSelf = template.callSelf.orEmpty(),
                callUser = template.callUser.orEmpty(),
                speakingStyle = template.speakingStyle.orEmpty(),
                replyLength = template.replyLength.orEmpty(),
                backgroundStory = template.backgroundStory.orEmpty(),
                enabledCapabilities = defaults,
            )
        }
    }

    /** 开关一项已实现能力；始终启用能力不可关闭。 */
    fun toggleCapability(capabilityId: String) {
        val spec = RoleCapabilityRegistry.spec(capabilityId) ?: return
        if (spec.alwaysEnabled) return
        if (spec.status != com.aichat.app.domain.role.CapabilityStatus.AVAILABLE) return
        _state.update { s ->
            val next = if (capabilityId in s.enabledCapabilities) s.enabledCapabilities - capabilityId else s.enabledCapabilities + capabilityId
            s.copy(enabledCapabilities = next)
        }
    }

    // ---- 角色参数（辅导老师教学设置、贴心朋友问候提示） ----

    fun onTutorSubjectChange(v: String) = _state.update { it.copy(tutorSubject = v) }
    fun onTutorDifficultyChange(v: String) = _state.update { it.copy(tutorDifficulty = v) }
    fun onTutorHeuristicChange(v: Boolean) = _state.update { it.copy(tutorHeuristic = v) }
    fun onTutorQuizCountChange(v: Int) = _state.update { it.copy(tutorQuizCount = v.coerceIn(TutorConfig.MIN_QUIZ_COUNT, TutorConfig.MAX_QUIZ_COUNT)) }
    fun onTutorPreferQuestionsChange(v: Boolean) = _state.update { it.copy(tutorPreferQuestions = v) }
    fun onTutorLanguageChange(v: String) = _state.update { it.copy(tutorLanguage = v) }

    fun onGreetingPromptInputChange(v: String) = _state.update { it.copy(greetingPromptInput = v) }

    fun addGreetingPrompt() {
        val text = _state.value.greetingPromptInput.trim().take(RoleConfigCodec.MAX_GREETING_CHARS)
        if (text.isEmpty()) return
        _state.update { s ->
            s.copy(
                greetingPromptInput = "",
                greetingPrompts = (s.greetingPrompts + text).distinct().take(RoleConfigCodec.MAX_GREETING_PROMPTS),
            )
        }
    }

    fun removeGreetingPrompt(text: String) = _state.update { s ->
        s.copy(greetingPrompts = s.greetingPrompts.filterNot { it == text })
    }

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
                    templateId = s.templateId,
                ).also { saved ->
                    // 能力配置随保存写入（新建时补上始终启用能力；编辑时保留当前开关）。
                    capabilityRepository.save(saved.id, RoleCapabilityPolicy.effective(s.enabledCapabilities))
                    // 老师配置与问候提示保存在对应能力的 configJson（不在私密记录里）。
                    capabilityRepository.saveConfig(
                        saved.id,
                        CapabilityIds.STUDY_EXPLAIN,
                        RoleConfigCodec.encodeTutor(
                            TutorConfig.normalize(
                                TutorConfig(
                                    subject = s.tutorSubject,
                                    difficulty = s.tutorDifficulty,
                                    heuristic = s.tutorHeuristic,
                                    quizCount = s.tutorQuizCount,
                                    preferQuestionsOverAnswers = s.tutorPreferQuestions,
                                    language = s.tutorLanguage,
                                )
                            )
                        ),
                    )
                    capabilityRepository.saveConfig(
                        saved.id,
                        CapabilityIds.COMPANION_GREETING,
                        RoleConfigCodec.encodeGreeting(com.aichat.app.domain.model.GreetingPrompts(s.greetingPrompts)),
                    )
                }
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

    private companion object {
        const val GENERAL_TEMPLATE = "general"
    }
}
