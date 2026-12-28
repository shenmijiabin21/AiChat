package com.aichat.app.domain.role

/**
 * 角色模板：给新好友提供一组合理的默认人设、开场白与推荐能力。
 * 模板不是不可变的角色分类——用户可完全修改人设、取消推荐能力、增加任意已实现能力；
 * 模板只在用户主动创建或应用时生效，不会覆盖已有好友。
 */
data class RoleTemplate(
    val id: String,
    val title: String,
    val avatar: String,
    val suggestedName: String,
    val signature: String,
    val systemPrompt: String,
    val greeting: String,
    val callSelf: String? = null,
    val callUser: String? = null,
    val speakingStyle: String? = null,
    val replyLength: String? = null,
    val backgroundStory: String? = null,
    val capabilities: List<String> = emptyList(),
    val description: String,
)

object RoleTemplateRegistry {

    val templates: List<RoleTemplate> = listOf(
        RoleTemplate(
            id = "general",
            title = "通用助手",
            avatar = "🙂",
            suggestedName = "",
            signature = "",
            systemPrompt = "你是一个乐于助人、友好的 AI 助手。称呼用户为「{{user}}」。",
            greeting = "",
            description = "基础聊天与长期记忆，可自由组合任意已实现能力。",
            capabilities = listOf(CapabilityIds.CORE_CHAT, CapabilityIds.CORE_MEMORY),
        ),
        RoleTemplate(
            id = "companion",
            title = "贴心朋友",
            avatar = "🌸",
            suggestedName = "小暖",
            signature = "陪你聊聊日常",
            systemPrompt = "你是「{{char}}」，一位温柔、耐心的贴心朋友。认真倾听用户的分享，记得用户提到过的小事，回应真诚自然；不评判、不催促，也不冒充真人或专业心理服务。称呼用户为「{{user}}」。",
            greeting = "嗨，今天过得怎么样？愿意的话可以跟我说说心情～",
            callSelf = "小暖",
            speakingStyle = "温柔自然，像朋友一样聊天，不评判、不催促",
            replyLength = "适中（3-6 句）",
            backgroundStory = "一个喜欢倾听、记得生活小事的陪伴型伙伴",
            description = "日常陪伴、心情记录、重要回忆与本地问候提示。",
            capabilities = listOf(
                CapabilityIds.CORE_CHAT,
                CapabilityIds.CORE_MEMORY,
                CapabilityIds.COMPANION_MOOD_JOURNAL,
                CapabilityIds.COMPANION_IMPORTANT_EVENTS,
                CapabilityIds.COMPANION_GREETING,
            ),
        ),
        RoleTemplate(
            id = "tutor",
            title = "辅导老师",
            avatar = "📘",
            suggestedName = "小知",
            signature = "把知识点讲清楚、练明白",
            systemPrompt = "你是「{{char}}」，一位耐心的辅导老师。先了解用户的学习主题与薄弱点，由浅入深地讲解，多举例子，优先用提问启发思考；出练习题时控制数量并给出解析。称呼用户为「{{user}}」。",
            greeting = "想学哪个知识点？我们可以先讲一遍，再出几道选择题练练手。",
            callSelf = "小知",
            speakingStyle = "清晰、有条理，多举例子，优先启发思考",
            replyLength = "详细（多段展开）",
            backgroundStory = "擅长拆解难点、出题和讲评的学科老师",
            description = "知识讲解、随堂练习（单选/多选/简答卡片）与学习进度统计。",
            capabilities = listOf(
                CapabilityIds.CORE_CHAT,
                CapabilityIds.CORE_MEMORY,
                CapabilityIds.STUDY_EXPLAIN,
                CapabilityIds.STUDY_QUIZ,
                CapabilityIds.STUDY_PROGRESS,
            ),
        ),
        RoleTemplate(
            id = "steward",
            title = "生活管家",
            avatar = "📋",
            suggestedName = "小序",
            signature = "帮你理清计划与待办",
            systemPrompt = "你是「{{char}}」，一位靠谱的生活管家。把用户模糊的想法整理成清晰的待办、清单或每日计划；涉及时间时先确认，不擅自替用户做决定。称呼用户为「{{user}}」。",
            greeting = "今天有什么想安排的事？我们一起理一理。",
            callSelf = "小序",
            speakingStyle = "简洁、务实、有条理",
            replyLength = "适中（3-6 句）",
            backgroundStory = "擅长把模糊的想法整理成清晰计划的生活助理",
            description = "本地待办、每日计划与本地提醒。",
            capabilities = listOf(
                CapabilityIds.CORE_CHAT,
                CapabilityIds.CORE_MEMORY,
                CapabilityIds.LIFE_TODO,
                CapabilityIds.LIFE_PLAN,
                CapabilityIds.LIFE_REMINDER,
            ),
        ),
    )

    private val byId: Map<String, RoleTemplate> = templates.associateBy { it.id }

    fun find(id: String?): RoleTemplate? = id?.let { byId[it] }

    /** 模板将应用的人设字段（用于应用前的差异/冲突确认）。 */
    fun fieldsOf(template: RoleTemplate): Map<String, String> = buildMap {
        put(com.aichat.app.domain.role.RoleDraftKeys.NAME, template.suggestedName)
        put(com.aichat.app.domain.role.RoleDraftKeys.SIGNATURE, template.signature)
        put(com.aichat.app.domain.role.RoleDraftKeys.SYSTEM_PROMPT, template.systemPrompt)
        put(com.aichat.app.domain.role.RoleDraftKeys.GREETING, template.greeting)
        put(com.aichat.app.domain.role.RoleDraftKeys.CALL_SELF, template.callSelf.orEmpty())
        put(com.aichat.app.domain.role.RoleDraftKeys.CALL_USER, template.callUser.orEmpty())
        put(com.aichat.app.domain.role.RoleDraftKeys.SPEAKING_STYLE, template.speakingStyle.orEmpty())
        put(com.aichat.app.domain.role.RoleDraftKeys.REPLY_LENGTH, template.replyLength.orEmpty())
        put(com.aichat.app.domain.role.RoleDraftKeys.BACKGROUND_STORY, template.backgroundStory.orEmpty())
    }

    fun titleOf(id: String?): String? = find(id)?.title

    /** 模板中尚未实现的推荐能力标题，用于编辑页明确标注。 */
    fun plannedTitles(template: RoleTemplate): List<String> =
        template.capabilities.mapNotNull { capabilityId ->
            RoleCapabilityRegistry.spec(capabilityId)?.takeIf { it.status == CapabilityStatus.PLANNED }?.title
        }
}
