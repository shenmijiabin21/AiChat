package com.aichat.app.domain.role

/**
 * 聊天页能力快捷动作（用户点击后只把提示文本填进输入框，不自动发送，由用户确认）。
 * 只列出当前已实现能力对应的动作；规划中能力不显示入口。
 * [focus] 标记该入口要「继续哪件事」，发送时传给上下文组装（P6-02）。
 */
data class RoleQuickAction(
    val capabilityId: String,
    val label: String,
    val prompt: String,
    val focus: RoleFocus? = null,
)

object RoleQuickActions {
    private val actions: List<RoleQuickAction> = listOf(
        RoleQuickAction(
            capabilityId = CapabilityIds.COMPANION_MOOD_JOURNAL,
            label = "记录心情",
            prompt = "我想记录一下现在的心情，请给我一个心情选择卡片。",
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.COMPANION_IMPORTANT_EVENTS,
            label = "记住这件事",
            prompt = "有件重要的事想让你帮我记住：",
            focus = RoleFocus(FocusType.EVENT),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.COMPANION_IMPORTANT_EVENTS,
            label = "接着上次",
            prompt = "接着上次没聊完的事继续聊聊吧，可以先问我进展如何。",
            focus = RoleFocus(FocusType.EVENT),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.STUDY_EXPLAIN,
            label = "讲解知识点",
            prompt = "请帮我讲解这个知识点：",
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.STUDY_QUIZ,
            label = "出题练习",
            prompt = "请围绕我最近正在学的知识点出 2 道选择题，先简要说明知识点，再给出题目和选项卡片。",
            focus = RoleFocus(FocusType.WEAK_STUDY),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.STUDY_PROGRESS,
            label = "复习薄弱点",
            prompt = "根据我最近的练习记录，帮我挑一个薄弱知识点再讲讲并出一道题。",
            focus = RoleFocus(FocusType.WEAK_STUDY),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.STUDY_QUIZ,
            label = "继续上次练习",
            prompt = "继续上次的练习，先回顾我上次的作答情况，再给出一道针对性的新题。",
            focus = RoleFocus(FocusType.LAST_ANSWER),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.LIFE_TODO,
            label = "创建待办",
            prompt = "帮我记一个待办事项：",
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.LIFE_PLAN,
            label = "今日计划",
            prompt = "帮我整理一下今天的计划：先看看我今天还剩哪些待办，再给出安排建议。",
            focus = RoleFocus(FocusType.TODO),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.LIFE_PLAN,
            label = "调整方案",
            prompt = "我想调整一下当前方案，请先复述现在的方案要点，再按我说的改动给出新版本，确认前旧方案仍然有效。",
            focus = RoleFocus(FocusType.PLAN),
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.LIFE_REMINDER,
            label = "设置提醒",
            prompt = "我想设置一个提醒：",
        ),
    )

    fun forEnabled(enabledIds: Set<String>): List<RoleQuickAction> =
        actions.filter { RoleCapabilityPolicy.canUse(enabledIds, it.capabilityId) }
}
