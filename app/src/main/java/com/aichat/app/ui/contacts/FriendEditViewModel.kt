package com.aichat.app.ui.contacts

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.avatar.AvatarStore
import com.aichat.app.data.datastore.SettingsStore
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.data.repository.ProviderRepository
import com.aichat.app.data.repository.RoleCapabilityRepository
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRequest
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ProviderConfig
import com.aichat.app.domain.model.TutorConfig
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.CapabilityStatus
import com.aichat.app.domain.role.RoleAiAssist
import com.aichat.app.domain.role.RoleAiScope
import com.aichat.app.domain.role.RoleAiSuggestion
import com.aichat.app.domain.role.RoleCapabilityPolicy
import com.aichat.app.domain.role.RoleCapabilityRegistry
import com.aichat.app.domain.role.RoleConfigCodec
import com.aichat.app.domain.role.RoleDraftData
import com.aichat.app.domain.role.RoleDraftKeys
import com.aichat.app.domain.role.RoleProfile
import com.aichat.app.domain.role.RoleProfileConflicts
import com.aichat.app.domain.role.RoleProfileField
import com.aichat.app.domain.role.RoleTemplate
import com.aichat.app.domain.role.RoleTemplatePlan
import com.aichat.app.domain.role.RoleTemplateRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 创建方式入口：自由描述 / 详细创建 / AI 辅助 / 模板（可混用同一份草稿）。 */
enum class RoleCreateEntry(val label: String) {
    FREE("自由描述"),
    DETAILED("详细创建"),
    AI("AI 辅助"),
    TEMPLATE("模板"),
}

data class TrialMessage(val role: ChatRole, val text: String)

enum class TrialStatus { IDLE, STREAMING, DONE, FAILED }

data class TrialState(
    /** 本次试聊使用的模型名称（发送前预览）。 */
    val model: String = "",
    val messages: List<TrialMessage> = emptyList(),
    /** 正在流式生成的回复文本。 */
    val streamingText: String = "",
    val status: TrialStatus = TrialStatus.IDLE,
    val error: String? = null,
) {
    val busy: Boolean get() = status == TrialStatus.STREAMING
}

data class RoleAiPreview(
    val scope: RoleAiScope,
    val model: String,
    val systemText: String,
    val userText: String,
)

data class RoleAiState(
    val scope: RoleAiScope = RoleAiScope.FILL_BLANK,
    /** 最近一次实际请求使用的模型（生成或失败后展示）。 */
    val modelLabel: String = "",
    /** 已确认待发送的请求（弹窗中展示具体模型与将发送的内容）。 */
    val pending: RoleAiPreview? = null,
    val isGenerating: Boolean = false,
    val suggestion: RoleAiSuggestion? = null,
    val error: String? = null,
    /** 已采用的字段 key（用于在建议列表上标记）。 */
    val adopted: Set<String> = emptySet(),
)

data class TemplatePrompt(
    val template: RoleTemplate,
    /** 模板将应用且与草稿现有内容不同的字段标签。 */
    val conflicts: List<Pair<String, String>>,
    /** 模板建议的能力（仅列出，由用户决定是否启用）。 */
    val suggestedCapabilities: List<String>,
)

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
    /** 扩展角色资料（P5）。 */
    val profile: RoleProfile = RoleProfile(),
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
    /** 创建入口（仅新建时展示）。 */
    val entry: RoleCreateEntry = RoleCreateEntry.FREE,
    /** 展开的资料分组（详细创建按需展开）。 */
    val expandedGroups: Set<String> = setOf(
        RoleProfileField.OCCUPATION.group,
    ),
    /** 自由描述原文（保留原文到本地字段，不强制调用模型）。 */
    val freeText: String = "",
    /** 模板应用预览（确认后写入草稿）。 */
    val templatePrompt: TemplatePrompt? = null,
    /** AI 辅助状态。 */
    val ai: RoleAiState = RoleAiState(),
    /** 非「AI 辅助」入口时，AI 面板是否展开（新建/编辑均可随时展开使用）。 */
    val aiExpanded: Boolean = false,
    /** 独立试聊（不落库）。 */
    val trial: TrialState = TrialState(),
    /** 当前是否处于预览模式。 */
    val previewing: Boolean = false,
    /** 是否正在试聊面板（试聊不落库）。 */
    val trialOpen: Boolean = false,
    /** 保存按钮进行中。 */
    val saving: Boolean = false,
    /** 3D 形象：已保存的有效本地模型引用（null = 内置默认人物）。 */
    val roleModelRef: String? = null,
    /** 原绑定的模型文件缺失（编辑页提示重新选择）。 */
    val roleModelMissing: Boolean = false,
    /** 本次新选择、尚未保存的候选模型引用（保存时提交，取消/离开时清理）。 */
    val pendingRoleModelRef: String? = null,
    val roleModelImporting: Boolean = false,
    val roleModelError: String? = null,
    /** 用户选择了内置人物，保存时清除绑定。 */
    val roleModelReset: Boolean = false,
) {
    val hasImageAvatar: Boolean get() = AvatarRefs.isImageRef(avatar)

    val templates: List<RoleTemplate> get() = RoleTemplateRegistry.templates

    /** 可开关的能力（已实现、非始终启用）。 */
    val toggleableCapabilities get() = RoleCapabilityRegistry.available.filter { !it.alwaysEnabled }

    /** 规划中、尚未实现的能力（只展示，不提供开关）。 */
    val plannedCapabilities get() = RoleCapabilityRegistry.planned

    val templateTitle: String? get() = RoleTemplateRegistry.titleOf(templateId)

    /** 表单分组的展示顺序。 */
    val profileGroups: List<String> get() = PROFILE_GROUPS

    val draft: RoleDraftData get() = RoleDraftData(
        name = name,
        signature = signature,
        systemPrompt = systemPrompt,
        greeting = greeting,
        callSelf = callSelf,
        callUser = callUser,
        speakingStyle = speakingStyle,
        replyLength = replyLength,
        backgroundStory = backgroundStory,
        profile = profile,
    )

    /** 预览用临时 Friend 对象（不写库）。 */
    val previewFriend get() = RoleAiAssist.previewFriend(
        draft = draft,
        id = friendId ?: "preview",
        createdAt = 0,
        updatedAt = 0,
        avatar = avatar,
        providerId = providerId,
        model = model.takeIf { it.isNotBlank() },
        temperature = temperatureText.toFloatOrNull(),
        topP = topPText.toFloatOrNull(),
        maxTokens = maxTokensText.toIntOrNull(),
    )

    /** 预览中的冲突提示（具体描述优先，仅作提醒不阻止保存）。 */
    val conflicts: List<com.aichat.app.domain.role.RoleProfileConflict> get() =
        RoleProfileConflicts.find(profile)

    val filledFieldCount: Int get() = draft.fields().count { it.key != RoleDraftKeys.NAME && draft.read(it.key).isNotBlank() }

    val hasAnyProfileContent: Boolean get() = !profile.isBlank

    companion object {
        val PROFILE_GROUPS = listOf("基本身份", "外貌形象", "世界观", "核心性格", "个人经历", "偏好与特长", "双方关系", "表达习惯", "生活与目标", "行为与能力", "自定义设定")
    }
}

@HiltViewModel
class FriendEditViewModel @Inject constructor(
    private val friendRepository: FriendRepository,
    private val providerRepository: ProviderRepository,
    private val capabilityRepository: RoleCapabilityRepository,
    private val avatarStore: AvatarStore,
    private val chatRepository: ChatRepository,
    private val userPreferences: SettingsStore,
    private val roleModelRepository: com.aichat.app.data.repository.RoleModelRepository,
    @com.aichat.app.di.ApplicationScope private val cleanupScope: kotlinx.coroutines.CoroutineScope,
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
    private var aiJob: Job? = null
    private var trialJob: Job? = null

    /** 编辑旧好友时保留的原始头像与声音等未改字段。 */
    private var loadedFriend: com.aichat.app.domain.model.Friend? = null

    init {
        viewModelScope.launch {
            providerRepository.providers.collect { list ->
                _state.update { it.copy(providers = list) }
            }
        }
        if (friendId != null) viewModelScope.launch {
            val friend = friendRepository.get(friendId)
            if (friend != null) {
                loadedFriend = friend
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
                        profile = friend.profile,
                        freeText = friend.profile.freeDescription,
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
                        expandedGroups = setOf(RoleProfileField.OCCUPATION.group),
                    )
                }
                viewModelScope.launch {
                    roleModelRepository.observeStatus(friendId).collect { status ->
                        _state.update { current ->
                            if (current.pendingRoleModelRef != null || current.roleModelReset) current
                            else current.copy(roleModelRef = status.ref, roleModelMissing = status.missing)
                        }
                    }
                }
            }
        }
    }

    // ---- 表单基础字段 ----

    fun onEntryChange(entry: RoleCreateEntry) = _state.update { it.copy(entry = entry) }
    fun toggleAiPanel() = _state.update { it.copy(aiExpanded = !it.aiExpanded) }
    fun onPreviewingChange(value: Boolean) = _state.update { it.copy(previewing = value, errorMessage = null) }
    fun toggleGroup(group: String) = _state.update { s ->
        val next = if (group in s.expandedGroups) s.expandedGroups - group else s.expandedGroups + group
        s.copy(expandedGroups = next)
    }

    fun expandAllGroups() = _state.update { it.copy(expandedGroups = FriendEditUiState.PROFILE_GROUPS.toSet()) }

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

    // ---- 角色扩展资料 ----

    fun onProfileFieldChange(field: RoleProfileField, value: String) = _state.update {
        it.copy(
            profile = it.profile.with(field, value),
            freeText = if (field == RoleProfileField.FREE_DESCRIPTION) value else it.freeText,
        )
    }
    fun onFieldKeyChange(key: String, value: String) = _state.update { s ->
        val draft = s.draft.with(key, value)
        s.copy(
            name = draft.name,
            signature = draft.signature,
            systemPrompt = draft.systemPrompt,
            greeting = draft.greeting,
            callSelf = draft.callSelf,
            callUser = draft.callUser,
            speakingStyle = draft.speakingStyle,
            replyLength = draft.replyLength,
            backgroundStory = draft.backgroundStory,
            profile = draft.profile,
        )
    }

    fun onProfileFieldChangeByKey(key: String, value: String) {
        val field = RoleProfileField.byKey(key) ?: return
        onProfileFieldChange(field, value)
    }

    fun onRelationshipModeChange(mode: String) = _state.update {
        it.copy(profile = it.profile.copy(relationshipMode = RoleDraftKeys.normalizeRelationshipMode(mode).ifBlank { RoleProfile.RELATIONSHIP_FIXED }))
    }

    fun addPersonalityTag(raw: String) {
        val tags = RoleDraftKeys.splitTags(raw)
        if (tags.isEmpty()) return
        _state.update { s ->
            val merged = (s.profile.personalityTags + tags).distinct().take(12)
            s.copy(profile = s.profile.copy(personalityTags = merged))
        }
    }

    fun removePersonalityTag(tag: String) = _state.update { s ->
        s.copy(profile = s.profile.copy(personalityTags = s.profile.personalityTags.filterNot { it == tag }))
    }

    fun onTraitChange(dimensionId: String, value: Int) = _state.update { s ->
        val traits = s.profile.personalityTraits.toMutableMap()
        val clamped = value.coerceIn(com.aichat.app.domain.role.PersonalityTraits.MIN, com.aichat.app.domain.role.PersonalityTraits.MAX)
        if (clamped == 0) traits.remove(dimensionId) else traits[dimensionId] = clamped
        s.copy(profile = s.profile.copy(personalityTraits = traits))
    }

    /** 自由描述：原文直接保留到本地自定义设定，供后续编辑/AI 参考，不自动调用模型。 */
    fun onFreeTextChange(value: String) {
        _state.update {
            it.copy(
                freeText = value,
                profile = it.profile.copy(freeDescription = value),
            )
        }
    }

    /** 把自由描述中的短句拆进昵称/关系等字段（本地规则，不调用模型）。 */
    fun applyFreeTextLocalSuggestions() {
        val text = _state.value.freeText.trim().ifEmpty { return }
        _state.update { s ->
            val name = suggestName(text) ?: s.name
            val relationship = suggestRelationship(text)
            val occupation = suggestOccupation(text)
            val profile = s.profile.copy(
                freeDescription = text,
                initialRelationship = s.profile.initialRelationship.ifBlank { relationship.orEmpty() },
                occupation = s.profile.occupation.ifBlank { occupation.orEmpty() },
            )
            s.copy(name = name, profile = profile)
        }
    }

    private fun suggestName(text: String): String? {
        val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
        val candidate = firstLine.take(16).substringBefore('，').substringBefore(',').substringBefore('。').substringBefore(' ').trim()
        return candidate.takeIf { it.length in 1..12 }
    }

    private fun suggestRelationship(text: String): String? =
        Regex("(?:是我的|是我|我们(?:是|在)[^，。,.]{0,6})?(朋友|同学|同事|恋人|伴侣|老师|学生|家人|青梅竹马|旅行中认识|旅行认识)")
            .find(text)?.value?.take(20)

    private fun suggestOccupation(text: String): String? =
        Regex("(?:一名|一位|是个|是位)?([\\u4e00-\\u9fff]{2,8}(?:师|生|员|家|手|师|编辑|设计师|画师|医生|护士|工程师|作家|学生))")
            .find(text)?.groupValues?.get(1)?.take(16)

    // ---- 模板 ----

    /** 点击模板：先展示将应用的人设、开场白与建议能力，不直接覆盖草稿。 */
    fun requestTemplate(templateId: String) {
        val template = RoleTemplateRegistry.find(templateId) ?: return
        if (!_state.value.isNew) return
        _state.update { s ->
            val fields = RoleTemplateRegistry.fieldsOf(template)
            val labels = s.draft.fields().associate { it.key to it.label }
            val conflicts = RoleTemplatePlan.conflictingLabels(s.draft, fields).map { label ->
                val key = fields.entries.firstOrNull { labels[it.key] == label }?.key
                label to (key?.let { fields[it] }.orEmpty())
            }
            val capabilities = RoleCapabilityRegistry.defaultEnabledForTemplate(templateId)
                .filterNot { it in RoleCapabilityRegistry.alwaysEnabledIds() }
                .mapNotNull { RoleCapabilityRegistry.spec(it)?.title }
            s.copy(templatePrompt = TemplatePrompt(template, conflicts, capabilities))
        }
    }

    fun dismissTemplatePrompt() = _state.update { it.copy(templatePrompt = null) }

    /** 确认应用模板；preserveExisting=true 时只填充当前为空的字段，否则保留冲突字段的原内容之外的填入。 */
    fun confirmTemplate(preserveExisting: Boolean) {
        val prompt = _state.value.templatePrompt ?: return
        val template = prompt.template
        val fields = RoleTemplateRegistry.fieldsOf(template)
        val defaults = RoleCapabilityRegistry.defaultEnabledForTemplate(template.id)
            .filterNot { it in RoleCapabilityRegistry.alwaysEnabledIds() }
            .toSet()
        _state.update { s ->
            if (!s.isNew) return@update s.copy(templatePrompt = null)
            val merged = RoleTemplatePlan.apply(s.draft, fields, preserveExisting)
            s.copy(
                templatePrompt = null,
                templateId = template.id,
                avatar = template.avatar,
                name = merged.name,
                signature = merged.signature,
                systemPrompt = merged.systemPrompt,
                greeting = merged.greeting,
                callSelf = merged.callSelf,
                callUser = merged.callUser,
                speakingStyle = merged.speakingStyle,
                replyLength = merged.replyLength,
                backgroundStory = merged.backgroundStory,
                profile = merged.profile,
                enabledCapabilities = defaults,
            )
        }
    }

    /** 兼容旧入口：直接应用模板（不弹确认），保留给已有调用方/测试。 */
    fun applyTemplate(templateId: String) {
        val template = RoleTemplateRegistry.find(templateId) ?: return
        val defaults = RoleCapabilityRegistry.defaultEnabledForTemplate(templateId)
            .filterNot { it in RoleCapabilityRegistry.alwaysEnabledIds() }
            .toSet()
        _state.update { s ->
            if (!s.isNew) return@update s
            val merged = RoleTemplatePlan.apply(s.draft, RoleTemplateRegistry.fieldsOf(template), preserveExisting = false)
            s.copy(
                templateId = template.id,
                avatar = template.avatar,
                name = merged.name,
                signature = merged.signature,
                systemPrompt = merged.systemPrompt,
                greeting = merged.greeting,
                callSelf = merged.callSelf,
                callUser = merged.callUser,
                speakingStyle = merged.speakingStyle,
                replyLength = merged.replyLength,
                backgroundStory = merged.backgroundStory,
                profile = merged.profile,
                enabledCapabilities = defaults,
            )
        }
    }

    /** 开关一项已实现能力；始终启用能力不可关闭。 */
    fun toggleCapability(capabilityId: String) {
        val spec = RoleCapabilityRegistry.spec(capabilityId) ?: return
        if (spec.alwaysEnabled) return
        if (spec.status != CapabilityStatus.AVAILABLE) return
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

    // ---- AI 辅助：预览 -> 确认发送 -> 生成 -> 逐项采用/放弃/重试 ----

    fun onAiScopeChange(scope: RoleAiScope) = _state.update { it.copy(ai = it.ai.copy(scope = scope, error = null, suggestion = null, adopted = emptySet())) }

    /** 先确认所用模型和将发送的内容（不直接调用模型）。 */
    fun prepareAiRequest() {
        val s = _state.value
        viewModelScope.launch {
            val scope = s.ai.scope
            val modelName = resolveAiModelName()
            val messages = RoleAiAssist.buildMessages(s.draft, scope, userPreferences.currentUserName())
            val systemText = messages.firstOrNull { it.role == ChatRole.SYSTEM }?.text.orEmpty()
            val userText = messages.lastOrNull()?.text.orEmpty()
            val runtime = resolveRuntime(s.providerId, s.model)
            _state.update {
                it.copy(
                    ai = it.ai.copy(
                        pending = RoleAiPreview(scope, modelName, systemText, userText),
                        // 未配置渠道时在预览中提示原因，允许用户取消。
                        error = if (runtime == null) "还没有可用的模型渠道或 API Key，无法生成；可先手动填写或稍后重试" else null,
                    )
                )
            }
        }
    }

    fun cancelAiPreview() = _state.update { it.copy(ai = it.ai.copy(pending = null)) }

    /** 确认后真正发送请求；取消请求会丢弃结果，不写入正式资料。 */
    fun sendAiRequest() {
        val s = _state.value
        val preview = s.ai.pending ?: return
        val base = s.draft
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _state.update { it.copy(ai = it.ai.copy(pending = null, isGenerating = true, suggestion = null, error = null, adopted = emptySet())) }
            val messages = RoleAiAssist.buildMessages(base, preview.scope, userPreferences.currentUserName())
            val runtime = resolveRuntime(s.providerId, s.model)
            if (runtime == null) {
                _state.update { it.copy(ai = it.ai.copy(isGenerating = false, error = "还没有可用的模型渠道或 API Key，无法生成；可先手动填写或稍后重试")) }
                return@launch
            }
            val modelLabel = "${runtime.provider.name} / ${runtime.model}"
            _state.update { it.copy(ai = it.ai.copy(modelLabel = modelLabel)) }
            val request = ChatRequest(
                model = runtime.model,
                messages = messages,
                temperature = 0.7f,
                maxTokens = 1400,
                stream = true,
            )
            val sb = StringBuilder()
            var failure: String? = null
            try {
                chatRepository.completeRequest(runtime.runtime, request).let { result ->
                    result.onSuccess { sb.append(it) }.onFailure { failure = it.message ?: "生成失败" }
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(ai = it.ai.copy(isGenerating = false)) }
                throw e
            } catch (e: Exception) {
                failure = e.message ?: "生成失败"
            }
            if (failure != null) {
                _state.update { it.copy(ai = it.ai.copy(isGenerating = false, error = failure)) }
                return@launch
            }
            val parsed = RoleAiAssist.parseResponse(
                raw = sb.toString(),
                base = base,
                scope = preview.scope,
                currentDraft = _state.value.draft,
            )
            parsed.onSuccess { suggestion ->
                _state.update { it.copy(ai = it.ai.copy(isGenerating = false, suggestion = suggestion, error = null)) }
            }.onFailure { error ->
                _state.update { it.copy(ai = it.ai.copy(isGenerating = false, suggestion = null, error = error.message ?: "模型返回格式异常")) }
            }
        }
    }

    fun cancelAiGeneration() {
        aiJob?.cancel()
        aiJob = null
        _state.update { it.copy(ai = it.ai.copy(isGenerating = false, error = null)) }
    }

    /** 采用单个建议字段；若当前草稿该字段在生成期间已被修改则保留用户的最新修改并提示。 */
    fun adoptAiField(key: String) {
        val s = _state.value
        val suggestion = s.ai.suggestion ?: return
        val check = RoleAiAssist.checkAdoptable(s.draft, suggestion, key)
        if (!check.ok) {
            _state.update { it.copy(ai = it.ai.copy(error = check.reason)) }
            return
        }
        _state.update { current ->
            val draft = RoleAiAssist.apply(current.draft, suggestion, setOf(key))
            current.copy(
                name = draft.name,
                signature = draft.signature,
                systemPrompt = draft.systemPrompt,
                greeting = draft.greeting,
                callSelf = draft.callSelf,
                callUser = draft.callUser,
                speakingStyle = draft.speakingStyle,
                replyLength = draft.replyLength,
                backgroundStory = draft.backgroundStory,
                profile = draft.profile,
                ai = current.ai.copy(adopted = current.ai.adopted + key, error = null),
            )
        }
    }

    fun adoptAllAiFields() {
        val suggestion = _state.value.ai.suggestion ?: return
        val keys = suggestion.fields.map { it.key }
        keys.forEach { key ->
            val current = _state.value
            val check = RoleAiAssist.checkAdoptable(current.draft, suggestion, key)
            if (check.ok) adoptAiField(key)
        }
    }

    /** 放弃整份建议，保留未选字段。 */
    fun discardAiSuggestion() = _state.update {
        it.copy(ai = it.ai.copy(suggestion = null, error = null, adopted = emptySet()))
    }

    // ---- 试聊（使用当前草稿与所选模型；不写入正式消息/记忆/关系/业务记录） ----

    fun sendTrialMessage(text: String) {
        val content = text.trim()
        if (content.isEmpty()) return
        val s = _state.value
        if (s.trial.busy) return
        viewModelScope.launch {
            val runtime = resolveRuntime(s.providerId, s.model)
            if (runtime == null) {
                _state.update { it.copy(trial = it.trial.copy(status = TrialStatus.FAILED, error = "还没有可用的模型渠道或 API Key，无法试聊")) }
                return@launch
            }
            val history = s.trial.messages.filter { it.role != ChatRole.SYSTEM } +
                TrialMessage(ChatRole.USER, content)
            val messages = RoleAiAssist.buildTrialMessages(
                draft = s.draft,
                history = history.map { ChatMessage.text(it.role, it.text) },
                userName = userPreferences.currentUserName(),
            )
            _state.update {
                it.copy(
                    trial = it.trial.copy(
                        model = runtime.model,
                        messages = history,
                        streamingText = "",
                        status = TrialStatus.STREAMING,
                        error = null,
                    )
                )
            }
            val request = ChatRequest(
                model = runtime.model,
                messages = messages,
                temperature = s.temperatureText.toFloatOrNull(),
                topP = s.topPText.toFloatOrNull(),
                maxTokens = s.maxTokensText.toIntOrNull(),
                stream = true,
            )
            var failure: String? = null
            var cancelled = false
            val sb = StringBuilder()
            trialJob?.cancel()
            trialJob = viewModelScope.launch {
                try {
                    chatRepository.streamTrial(runtime.runtime, request) { delta ->
                        sb.append(delta)
                        _state.update { it.copy(trial = it.trial.copy(streamingText = sb.toString())) }
                    }.let { result ->
                        result.onFailure { failure = it.message ?: "试聊请求失败" }
                    }
                } catch (e: CancellationException) {
                    cancelled = true
                    _state.update { it.copy(trial = it.trial.copy(streamingText = "", status = TrialStatus.IDLE, error = null)) }
                } catch (e: Exception) {
                    failure = e.message ?: "试聊请求失败"
                }
                if (!cancelled) {
                    val reply = sb.toString().trim()
                    if (failure != null) {
                        _state.update { it.copy(trial = it.trial.copy(streamingText = "", status = TrialStatus.FAILED, error = failure)) }
                    } else if (reply.isEmpty()) {
                        _state.update { it.copy(trial = it.trial.copy(streamingText = "", status = TrialStatus.FAILED, error = "模型没有返回内容")) }
                    } else {
                        _state.update {
                            it.copy(
                                trial = it.trial.copy(
                                    messages = it.trial.messages + TrialMessage(ChatRole.ASSISTANT, reply),
                                    streamingText = "",
                                    status = TrialStatus.DONE,
                                    error = null,
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun stopTrial() {
        trialJob?.cancel()
        trialJob = null
        _state.update { it.copy(trial = it.trial.copy(streamingText = "", status = TrialStatus.IDLE)) }
    }

    /** 清空试聊记录；试聊本来就不落库。 */
    fun clearTrial() {
        trialJob?.cancel()
        trialJob = null
        _state.update { it.copy(trial = TrialState(model = it.trial.model)) }
    }

    /** 进入试聊面板（从预览页）。 */
    fun startTrial() = _state.update { it.copy(previewing = true, trialOpen = true) }

    /** 退出试聊时停止请求并清空会话内容（不写入任何持久化数据），回到预览。 */
    fun exitTrial() {
        trialJob?.cancel()
        trialJob = null
        _state.update { it.copy(trial = TrialState(), trialOpen = false) }
    }

    private suspend fun resolveRuntime(providerId: String?, model: String?): ResolvedAi? {
        val provider = providerId?.let { providerRepository.get(it) } ?: providerRepository.findFirstEnabled() ?: return null
        if (!provider.isEnabled) return null
        val key = providerRepository.apiKey(provider.id) ?: return null
        val modelId = model?.takeIf { it.isNotBlank() } ?: provider.defaultModel?.takeIf { it.isNotBlank() }
            ?: provider.modelIds.firstOrNull() ?: return null
        return ResolvedAi(provider, modelId, key)
    }

    private suspend fun resolveAiModelName(): String {
        val s = _state.value
        val provider = s.providerId?.let { providerRepository.get(it) } ?: providerRepository.findFirstEnabled()
        val modelId = s.model.takeIf { it.isNotBlank() } ?: provider?.defaultModel?.takeIf { it.isNotBlank() } ?: provider?.modelIds?.firstOrNull()
        return if (modelId != null) "${provider?.name ?: "渠道"} / $modelId" else "未配置可用模型"
    }

    private data class ResolvedAi(val provider: ProviderConfig, val model: String, val key: String) {
        val runtime get() = com.aichat.app.data.remote.ProviderRuntime(
            provider.type,
            provider.baseUrl,
            key,
            allowCleartext = provider.allowCleartext,
        )
    }

    // ---- 头像 / 保存 / 导出 / 克隆 ----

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

    // ---- 3D 形象（多模型与好友绑定） ----

    /** 选择本地 VRM：先复制并做结构校验，作为待保存候选；保存时才提交绑定。 */
    fun onRoleModelPicked(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(roleModelImporting = true, roleModelError = null) }
            when (val result = roleModelRepository.stageFromUri(uri)) {
                is com.aichat.app.data.repository.RoleModelImport.Bound -> {
                    val previous = _state.value.pendingRoleModelRef
                    _state.update {
                        it.copy(
                            pendingRoleModelRef = result.ref,
                            roleModelReset = false,
                            roleModelMissing = false,
                            roleModelImporting = false,
                            roleModelError = null,
                        )
                    }
                    if (previous != null && previous != result.ref) roleModelRepository.discardIfUnreferenced(previous)
                }
                is com.aichat.app.data.repository.RoleModelImport.Failed ->
                    _state.update { it.copy(roleModelImporting = false, roleModelError = result.message) }
            }
        }
    }

    /** 恢复内置默认人物（保存时清除绑定）。 */
    fun onRoleModelReset() {
        val pending = _state.value.pendingRoleModelRef
        if (pending != null) {
            viewModelScope.launch { roleModelRepository.discardIfUnreferenced(pending) }
        }
        _state.update {
            it.copy(
                pendingRoleModelRef = null,
                roleModelReset = true,
                roleModelRef = null,
                roleModelMissing = false,
                roleModelError = null,
            )
        }
    }

    /** 放弃当前候选（回到已保存状态）。 */
    fun onRoleModelCancelPending() {
        val pending = _state.value.pendingRoleModelRef ?: return
        viewModelScope.launch { roleModelRepository.discardIfUnreferenced(pending) }
        _state.update { it.copy(pendingRoleModelRef = null) }
    }

    fun save() {
        val s = _state.value
        if (s.name.isBlank()) {
            _state.update { it.copy(errorMessage = "请填写昵称") }
            return
        }
        if (com.aichat.app.domain.role.RoleProfileCodec.exceedsLimit(s.profile)) {
            _state.update { it.copy(errorMessage = "角色资料内容过长，请精简后再保存") }
            return
        }
        val temperature = s.temperatureText.toFloatOrNull()
        val topP = s.topPText.toFloatOrNull()
        val maxTokens = s.maxTokensText.toIntOrNull()
        _state.update { it.copy(saving = true) }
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
                    profile = s.profile,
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
                    // 3D 形象：先提交新候选或清除绑定；均按引用计数清理不再使用的旧文件。
                    when {
                        s.pendingRoleModelRef != null -> {
                            val committed = roleModelRepository.commitStaged(saved.id, s.pendingRoleModelRef)
                            if (!committed) {
                                roleModelRepository.discardIfUnreferenced(s.pendingRoleModelRef)
                                _state.update { it.copy(pendingRoleModelRef = null, roleModelError = "保存形象失败，已保留原形象") }
                            }
                        }
                        s.roleModelReset -> roleModelRepository.reset(saved.id)
                    }
                    // 未换模型时，新建好友的人设保存前已写入的临时绑定沿用；编辑页仅在有改动时覆盖。
                }
            }.onSuccess {
                // 旧图片头像已不再被引用时删除，避免残留文件。
                val old = originalAvatar
                if (old != null && old != s.avatar) avatarStore.delete(old)
                _state.update { it.copy(saved = true, errorMessage = null, saving = false) }
            }.onFailure { error -> _state.update { it.copy(errorMessage = error.message ?: "保存失败", saving = false) } }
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

    override fun onCleared() {
        aiJob?.cancel()
        trialJob?.cancel()
        // 未保存的候选模型文件随页面销毁清理（已保存绑定的文件保留）；应用级作用域不随页面取消。
        _state.value.pendingRoleModelRef?.let { ref ->
            cleanupScope.launch { runCatching { roleModelRepository.discardIfUnreferenced(ref) } }
        }
        super.onCleared()
    }

    private companion object {
        const val GENERAL_TEMPLATE = "general"
    }
}
