package com.aichat.app.domain.role

import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.TutorConfig

/**
 * 把角色配置与用户明确授权分享的数据组合成上下文片段（纯逻辑）：
 * - 辅导老师教学参数（科目/难度/讲解方式/题量）只在启用 knowledge explain 时带上；
 * - 重要事件只有用户逐条开启 shareable 且能力启用时才进入上下文；
 * - 心情日记、答题尝试、待办/提醒等私密记录不会自动进入上下文。
 */
object RoleContextBuilder {

    fun tutorConfigPrompt(config: TutorConfig): String {
        if (config.subject.isBlank() && config.difficulty.isBlank() && config.language.isBlank() && !config.heuristic && config.quizCount == 3) {
            return ""
        }
        return buildString {
            append("【教学设置】")
            if (config.subject.isNotBlank()) append("科目：${config.subject}。")
            append("难度：${config.difficulty}。")
            if (config.heuristic) append("讲解方式：先提问引导用户思考，再给出讲解。")
            if (config.preferQuestionsOverAnswers) append("优先提问而不是直接给答案。")
            append("一次练习建议 ${config.quizCount} 道题。")
            if (config.language.isNotBlank()) append("使用语言：${config.language}。")
        }
    }

    fun shareableEventsPrompt(events: List<ImportantEvent>): String {
        // 只接受用户逐条开启 shareable 的事件，避免调用方误传私密事件进入上下文。
        val shared = events.filter { it.shareable }
        if (shared.isEmpty()) return ""
        return buildString {
            append("【用户确认可分享的重要事件】（仅以下条目经用户明确允许进入上下文）\n")
            shared.take(MAX_EVENTS).forEach { event ->
                append("- ").append(event.title)
                if (event.detail.isNotBlank()) append("：").append(event.detail.take(200))
                append('\n')
            }
        }.trimEnd()
    }

    fun compose(
        enabledIds: Set<String>,
        tutorConfig: TutorConfig?,
        shareableEvents: List<ImportantEvent>,
    ): String {
        val parts = mutableListOf<String>()
        if (tutorConfig != null && RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.STUDY_EXPLAIN)) {
            tutorConfigPrompt(tutorConfig).takeIf { it.isNotBlank() }?.let { parts += it }
        }
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.COMPANION_IMPORTANT_EVENTS)) {
            shareableEventsPrompt(shareableEvents).takeIf { it.isNotBlank() }?.let { parts += it }
        }
        return parts.joinToString("\n\n")
    }

    const val MAX_EVENTS = 8
}
