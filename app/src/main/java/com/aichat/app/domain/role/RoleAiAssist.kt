package com.aichat.app.domain.role

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** AI 辅助角色生成的范围：整份生成、只补空缺、只补背景、或润色现有文字。 */
enum class RoleAiScope(val label: String, val description: String) {
    FULL("生成完整人设", "根据一段描述写出整份角色资料，只填写合理的推断"),
    FILL_BLANK("只补空缺", "保留已手动填写的内容，只补充仍为空的字段"),
    BACKGROUND("只补背景", "只补充世界观、生活背景与经历，保留已填的性格和表达不变"),
    POLISH("润色语气", "保留已有设定与事实，只改写表达使其更清晰自然");

    companion object {
        val all: List<RoleAiScope> = entries
    }
}

/** 一次 AI 辅助请求：携带发送前预览所需的字段快照，避免生成期间用户继续编辑被旧结果覆盖。 */
data class RoleAiPrompt(val scope: RoleAiScope, val draft: RoleDraftData)

/** 单个字段的 AI 建议与当前草稿的差异。 */
data class RoleAiFieldSuggestion(
    val key: String,
    val label: String,
    val group: String,
    val original: String,
    val proposed: String,
) {
    /** 差异文本（长文本前几个不同的片段）；文本被清空或完全相同时返回空。 */
    fun preview(): String {
        if (original.isBlank()) return proposed.take(PREVIEW_CHARS)
        val index = original.zip(proposed).indexOfFirst { (a, b) -> a != b }.let { firstDiff ->
            if (firstDiff >= 0) firstDiff else if (original.length != proposed.length) minOf(original.length, proposed.length) else -1
        }
        if (index < 0) return ""
        val start = (index - 12).coerceAtLeast(0)
        val originalSlice = original.substring(start, (index + 36).coerceAtMost(original.length))
        val proposedSlice = proposed.substring(start.coerceAtMost(proposed.length), (index + 36).coerceAtMost(proposed.length))
        return "原：…$originalSlice…\n新：…$proposedSlice…"
    }

    companion object {
        const val PREVIEW_CHARS = 80
    }
}

data class RoleAiSuggestion(
    /** 比较与采用时使用的请求快照（即生成发起时的草稿）。 */
    val base: RoleDraftData,
    val scope: RoleAiScope,
    val fields: List<RoleAiFieldSuggestion>,
    /** 本次结果基于旧草稿、期间用户又改过其他字段时给出提示，采用时只写入仍等于快照的字段。 */
    val staleFields: List<String> = emptyList(),
    /** 模型返回无法解析的说明（此时 fields 为空，草稿完全不变）。 */
    val warning: String? = null,
)

data class RoleAiCheck(val ok: Boolean, val reason: String = "")

/** AI 辅助角色的纯逻辑：提示词、响应解析、差异与合并。不依赖 Android，便于单元测试。 */
object RoleAiAssist {

    const val MAX_INPUT_CHARS = 4000

    /** 「只补背景」范围允许补充的字段。 */
    val BACKGROUND_KEYS: Set<String> = setOf(
        RoleDraftKeys.BACKGROUND_STORY,
        RoleDraftKeys.WORLD_ERA,
        RoleDraftKeys.WORLD_LOCATION,
        RoleDraftKeys.LIVING_ENVIRONMENT,
        RoleDraftKeys.WORLD_RULES,
        RoleDraftKeys.KNOWLEDGE_BOUNDARY,
        RoleDraftKeys.OCCUPATION,
        RoleDraftKeys.ORIGIN,
        RoleDraftKeys.UPBRINGING,
        RoleDraftKeys.FAMILY,
        RoleDraftKeys.IMPORTANT_PEOPLE,
        RoleDraftKeys.WORK_STUDY_EXPERIENCE,
        RoleDraftKeys.LIFE_TURNING_POINT,
        RoleDraftKeys.DAILY_ROUTINE,
        RoleDraftKeys.FREQUENT_PLACES,
        RoleDraftKeys.FAMILY_AND_FRIENDS,
        RoleDraftKeys.RECENT_WORRIES,
        RoleDraftKeys.SHORT_TERM_PLANS,
        RoleDraftKeys.LONG_TERM_DREAMS,
    )

    /**
     * 用户可见的待发送内容预览：系统指令（固定，不随用户数据变化外发）+ 用户消息。
     * 只包含当前草稿填写的内容；未配置渠道/断网时仍可查看。
     */
    fun buildMessages(draft: RoleDraftData, scope: RoleAiScope, userName: String? = null): List<ChatMessage> {
        val draftJson = buildJsonObject {
            draft.fields().forEach { field ->
                if (field.key == RoleDraftKeys.PERSONALITY_TAGS || field.key == RoleDraftKeys.PERSONALITY_TRAITS) return@forEach
                val value = draft.read(field.key).trim().take(MAX_INPUT_CHARS)
                if (value.isNotEmpty()) put(field.key, value)
            }
            if (draft.profile.personalityTags.isNotEmpty()) {
                putJsonArray(RoleDraftKeys.PERSONALITY_TAGS) { draft.profile.personalityTags.forEach { add(JsonPrimitive(it)) } }
            }
            val traits = PersonalityTraits.normalize(draft.profile.personalityTraits)
            if (traits.isNotEmpty()) {
                putJsonObject(RoleDraftKeys.PERSONALITY_TRAITS) {
                    traits.forEach { (id, value) -> put(id, value) }
                }
            }
        }
        val instruction = buildString {
            append("你是角色设定助手。根据用户提供的角色描述与当前草稿，输出一份适合长期聊天的人格设定。\n")
            append("输出要求：只输出一个 JSON 对象，不要 Markdown 代码块，不要额外说明。\n")
            append("可用字段（未知或不需要的留空字符串，不要编造用户未涉及的重大事实）：\n")
            append("name, signature, callSelf, callUser, speakingStyle, replyLength, greeting, backgroundStory, ")
            append(RoleProfileField.entries.joinToString(", ") { it.key })
            append(", personalityTags（字符串数组，2-6 个短标签）, personalityTraits（对象：social/thinking/humor/initiative/warmth/directness/independence/energy，取值 -2..2，0 表示均衡）, ")
            append("relationshipMode（fixed=固定关系，dynamic=动态发展）, systemPrompt。\n")
            append("本次范围：${scope.label} —— ${scope.description}。\n")
            when (scope) {
                RoleAiScope.FILL_BLANK -> append("只输出当前草稿中为空、且能从用户描述合理推断的字段；已有内容的字段不要输出。\n")
                RoleAiScope.BACKGROUND -> append("只输出与背景相关的字段：backgroundStory、worldEra、worldLocation、livingEnvironment、worldRules、knowledgeBoundary、occupation、origin、upbringing、family、importantPeople、workStudyExperience、lifeTurningPoint、dailyRoutine、frequentPlaces、familyAndFriends、recentWorries、shortTermPlans、longTermDreams；且只补草稿中为空的字段，已有内容不要覆盖。\n")
                RoleAiScope.POLISH -> append("只输出已填写但表达可更清晰自然的字段，保持事实、语气和长度级别不变；未填写的字段不要输出。\n")
                RoleAiScope.FULL -> append("尽量给出完整设定；用户没有提到的字段留空，不要编造具体人名或敏感事实。\n")
            }
            append("性格要能体现为具体行为：优先保留用户明确写下的情境与例外；回答风格自然，不要机械重复口头禅或示例台词。\n")
            append("systemPrompt 支持 {{char}} 与 {{user}} 占位符，用来概括角色的核心设定（150 字内为宜）。\n")
            append("replyLength 建议取：简洁（1-3 句）/ 适中（3-6 句）/ 详细（多段展开）之一。\n")
        }
        val userText = buildString {
            if (!userName.isNullOrBlank()) append("用户昵称：$userName（仅作称呼参考）。\n")
            append("当前角色草稿（仅已填写字段）：\n")
            append(draftJson.toString().take(MAX_INPUT_CHARS))
        }
        return listOf(
            ChatMessage.text(ChatRole.SYSTEM, instruction),
            ChatMessage.text(ChatRole.USER, userText),
        )
    }

    /** 一次试聊请求：使用当前草稿（可含未保存的修改）与所选试聊历史，不落库。 */
    fun buildTrialMessages(
        draft: RoleDraftData,
        history: List<ChatMessage>,
        userName: String? = null,
    ): List<ChatMessage> {
        val previewFriend = previewFriend(draft, id = "trial", createdAt = 0, updatedAt = 0)
        val systemText = buildString {
            append(
                com.aichat.app.domain.prompt.PromptBuilder.buildSystemPrompt(
                    friendSystemPrompt = previewFriend.systemPrompt,
                    charName = previewFriend.name,
                    userName = userName,
                    persona = com.aichat.app.domain.prompt.PersonaFields.compose(previewFriend),
                )
            )
            append("\n\n【试聊说明】\n")
            append("现在是与该角色的试聊。请按以上设定自然回复用户；试聊内容不会写入正式聊天记录、记忆或角色业务数据。")
        }
        return listOf(ChatMessage.text(ChatRole.SYSTEM, systemText)) + history
    }

    /** 由草稿构造用于预览/试聊/提示词拼接的临时 Friend 对象（不写入数据库）。 */
    fun previewFriend(
        draft: RoleDraftData,
        id: String,
        createdAt: Long,
        updatedAt: Long,
        avatar: String = "🙂",
        providerId: String? = null,
        model: String? = null,
        temperature: Float? = null,
        topP: Float? = null,
        maxTokens: Int? = null,
    ) = com.aichat.app.domain.model.Friend(
        id = id,
        name = draft.name.trim().ifBlank { "未命名角色" },
        avatar = avatar,
        signature = draft.signature.trim(),
        status = "online",
        systemPrompt = draft.systemPrompt.trim(),
        greeting = draft.greeting.trim(),
        temperature = temperature,
        topP = topP,
        maxTokens = maxTokens,
        providerId = providerId,
        model = model,
        createdAt = createdAt,
        updatedAt = updatedAt,
        callUser = draft.callUser.trim().takeIf { it.isNotEmpty() },
        callSelf = draft.callSelf.trim().takeIf { it.isNotEmpty() },
        speakingStyle = draft.speakingStyle.trim().takeIf { it.isNotEmpty() },
        replyLength = draft.replyLength.trim().takeIf { it.isNotEmpty() },
        backgroundStory = draft.backgroundStory.trim().takeIf { it.isNotEmpty() },
        profile = draft.profile,
    )

    /** 解析模型返回：容忍 Markdown 代码块和前后说明文字；格式异常返回 failed。 */
    fun parseResponse(
        raw: String,
        base: RoleDraftData,
        scope: RoleAiScope,
        currentDraft: RoleDraftData,
        extraSourceTexts: Map<String, String> = emptyMap(),
    ): Result<RoleAiSuggestion> {
        val obj = extractJsonObject(raw) ?: return Result.failure(IllegalStateException("模型返回的不是有效的 JSON 对象，可重试或手动填写"))
        val fields = linkedMapOf<String, String>()
        val labels = base.fields().associateBy { it.key }
        obj.forEach { (key, element) ->
            when (key) {
                RoleDraftKeys.PERSONALITY_TAGS -> {
                    val tags = when {
                        element is kotlinx.serialization.json.JsonArray -> element.mapNotNull { it.jsonPrimitive.contentOrNull }
                        element is JsonPrimitive -> element.contentOrNull?.let { RoleDraftKeys.splitTags(it) }
                        else -> null
                    }?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct()?.take(12).orEmpty()
                    if (tags.isNotEmpty()) fields[key] = tags.joinToString("、")
                }
                RoleDraftKeys.PERSONALITY_TRAITS -> {
                    val traits = parseTraits(element)
                    if (traits.isNotEmpty()) fields[key] = PersonalityTraits.text(traits)
                }
                RoleDraftKeys.RELATIONSHIP_MODE -> {
                    val mode = when (element) {
                        is JsonPrimitive -> element.contentOrNull
                        else -> null
                    }
                    val normalized = normalizeMode(mode)
                    if (normalized != null) {
                        fields[key] = if (normalized == RoleProfile.RELATIONSHIP_DYNAMIC) {
                            RoleDraftKeys.RELATIONSHIP_DYNAMIC_TEXT
                        } else {
                            RoleDraftKeys.RELATIONSHIP_FIXED_TEXT
                        }
                    }
                }
                else -> {
                    if (key !in labels) return@forEach
                    val text = primitiveText(element)?.trim().orEmpty()
                    if (text.isNotEmpty()) fields[key] = text.take(MAX_FIELD_CHARS)
                }
            }
        }
        if (fields.isEmpty()) {
            return Result.failure(IllegalStateException("模型没有返回可使用的角色字段，可重试或手动填写"))
        }
        // 只保留与草稿相比有变化的字段（scope 决定只补空/只润色）/ 有变化才展示。
        val changes = base.fields().mapNotNull { field ->
            val proposed = fields[field.key] ?: return@mapNotNull null
            val original = base.read(field.key)
            if (proposed.trim() == original.trim()) return@mapNotNull null
            if ((scope == RoleAiScope.FILL_BLANK || scope == RoleAiScope.BACKGROUND) && original.isNotBlank()) return@mapNotNull null
            if (scope == RoleAiScope.BACKGROUND && field.key !in BACKGROUND_KEYS) return@mapNotNull null
            if (scope == RoleAiScope.POLISH && original.isBlank()) return@mapNotNull null
            // 生成期间用户已改动该字段：不使用旧请求结果覆盖用户的后续修改。
            if (currentDraft.read(field.key).trim() != original.trim()) return@mapNotNull null
            RoleAiFieldSuggestion(field.key, field.label, field.group, original, proposed)
        }
        if (changes.isEmpty()) {
            return Result.failure(IllegalStateException("模型建议与当前草稿没有差异"))
        }
        val stale = base.fields().filter { field ->
            val now = currentDraft.read(field.key).trim()
            now != base.read(field.key).trim() && changes.none { it.key == field.key }
        }.map { it.label }
        return Result.success(RoleAiSuggestion(base = base, scope = scope, fields = changes, staleFields = stale))
    }

    /** 逐项采用/整体采用：只把建议字段写入提供的草稿（通常是最新草稿），其余字段保持不变。 */
    fun apply(draft: RoleDraftData, suggestion: RoleAiSuggestion, keys: Set<String>): RoleDraftData {
        var result = draft
        suggestion.fields.forEach { field ->
            if (field.key in keys) result = result.with(field.key, field.proposed)
        }
        return result
    }

    /** 采用前检查：字段是否仍与生成时的快照一致，避免覆盖生成期间的编辑。 */
    fun checkAdoptable(current: RoleDraftData, suggestion: RoleAiSuggestion, key: String): RoleAiCheck {
        val field = suggestion.fields.firstOrNull { it.key == key }
            ?: return RoleAiCheck(false, "该字段已不可用")
        val currentText = current.read(key).trim()
        val baseText = suggestion.base.read(key).trim()
        if (currentText != baseText && currentText.isNotEmpty()) {
            return RoleAiCheck(false, "「${field.label}」在生成期间已被修改，未覆盖；请重新生成")
        }
        if (currentText == field.proposed.trim()) {
            return RoleAiCheck(false, "「${field.label}」已是该内容")
        }
        return RoleAiCheck(true)
    }

    /** 读取 PersonalityTraits：接受对象（含数字或文本）与文本两种格式，越界截到 -2..2。 */
    internal fun parseTraits(element: kotlinx.serialization.json.JsonElement): Map<String, Int> {
        if (element !is JsonObject) {
            val text = primitiveText(element).orEmpty()
            return RoleDraftKeys.splitTraits(text)
        }
        val raw = mutableMapOf<String, Int>()
        element.forEach { (id, value) ->
            val num = when (value) {
                is JsonPrimitive -> value.contentOrNull?.let {
                    val n = it.trim().toIntOrNull()
                    n ?: if (value.booleanOrNull != null) null else Regex("([+-]?\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull()
                }
                else -> null
            } ?: 0
            raw[id] = num.coerceIn(PersonalityTraits.MIN, PersonalityTraits.MAX)
        }
        return PersonalityTraits.normalize(raw)
    }

    internal fun normalizeMode(value: String?): String? {
        val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            raw == RoleProfile.RELATIONSHIP_FIXED || raw == RoleProfile.RELATIONSHIP_DYNAMIC -> raw
            raw.contains("动态") || raw.equals("dynamic", ignoreCase = true) -> RoleProfile.RELATIONSHIP_DYNAMIC
            raw.contains("固定") || raw.contains("稳定") || raw.equals("fixed", ignoreCase = true) -> RoleProfile.RELATIONSHIP_FIXED
            else -> null
        }
    }

    private fun primitiveText(element: kotlinx.serialization.json.JsonElement?): String? =
        when (element) {
            is JsonPrimitive -> element.contentOrNull
            is kotlinx.serialization.json.JsonArray -> element.mapNotNull { primitiveText(it) }.joinToString("、")
            else -> null
        }

    private fun extractJsonObject(raw: String): JsonObject? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val candidates = mutableListOf<String>()
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(text)
        if (fence != null) candidates += fence.groupValues[1].trim()
        candidates += text
        val first = text.indexOf('{')
        val last = text.lastIndexOf('}')
        if (first in 0 until last) candidates += text.substring(first, last + 1)
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        for (candidate in candidates.distinct()) {
            runCatching { json.parseToJsonElement(candidate).jsonObject }.getOrNull()?.let { obj ->
                if (obj.isNotEmpty()) return obj
            }
        }
        return null
    }

    private const val MAX_FIELD_CHARS = 2000

    private fun kotlinx.serialization.json.JsonArrayBuilder.add(value: JsonPrimitive) {
        add(value as kotlinx.serialization.json.JsonElement)
    }
}
