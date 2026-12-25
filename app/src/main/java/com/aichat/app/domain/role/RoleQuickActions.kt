package com.aichat.app.domain.role

/**
 * 聊天页能力快捷动作（用户点击后只把提示文本填进输入框，不自动发送，由用户确认）。
 * 只列出当前已实现能力对应的动作；规划中能力不显示入口。
 */
data class RoleQuickAction(
    val capabilityId: String,
    val label: String,
    val prompt: String,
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
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.STUDY_PROGRESS,
            label = "复习薄弱点",
            prompt = "根据我最近的练习记录，帮我挑一个薄弱知识点再讲讲并出一道题。",
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.LIFE_TODO,
            label = "创建待办",
            prompt = "帮我记一个待办事项：",
        ),
        RoleQuickAction(
            capabilityId = CapabilityIds.LIFE_PLAN,
            label = "今日计划",
            prompt = "帮我整理一下今天的计划。",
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
