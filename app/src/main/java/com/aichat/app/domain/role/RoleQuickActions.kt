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
            capabilityId = CapabilityIds.STUDY_QUIZ,
            label = "出题练习",
            prompt = "请围绕我最近正在学的知识点出 2 道选择题，先简要说明知识点，再给出题目和选项卡片。",
        ),
    )

    fun forEnabled(enabledIds: Set<String>): List<RoleQuickAction> =
        actions.filter { RoleCapabilityPolicy.canUse(enabledIds, it.capabilityId) }
}
