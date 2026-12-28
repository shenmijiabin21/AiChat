package com.aichat.app.domain.role

import com.aichat.app.domain.model.EventFollowUp
import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.PlanItem
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.TodoItem
import com.aichat.app.domain.model.TutorConfig

/**
 * 把角色配置与用户明确授权分享的数据组合成上下文片段（纯逻辑，P6-02 统一范围）：
 * - 辅导老师教学参数（科目/难度/讲解方式/题量）只在启用知识解释时带上；
 * - 重要事件只有用户逐条开启 shareable、能力启用、未标记「不再提起」且在允许范围内才进入上下文；
 * - 待办、学习进度、当前方案只在好友主私聊并按能力启用；独立话题关闭共享记忆时全部不读；
 * - 群聊不自动带入私聊事件、日记、作答和待办；
 * - 心情日记、答题尝试明细、提醒等私密记录不会自动进入上下文。
 */
object RoleContextBuilder {

    const val MAX_EVENTS = 8
    const val MAX_TODOS = 12
    const val MAX_ATTEMPTS = 6
    const val MAX_PLAN_CHARS = 1500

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

    fun shareableEventsPrompt(
        events: List<ImportantEvent>,
        todayStart: Long = ReminderTime.startOfDay(System.currentTimeMillis()),
        excludedIds: Set<String> = emptySet(),
        focus: RoleFocus? = null,
    ): String {
        // 只接受用户逐条开启 shareable 的事件，避免调用方误传私密事件进入上下文。
        val shared = events.filter { it.shareable && it.followUp != EventFollowUp.DROPPED && it.id !in excludedIds }
        if (shared.isEmpty()) return ""
        val ordered = if (focus?.type == FocusType.EVENT && focus.targetId != null) {
            shared.sortedBy { if (it.id == focus.targetId) 0 else 1 }
        } else {
            // 待跟进事件优先，其次按发生时间由近到远。
            shared.sortedWith(compareBy<ImportantEvent> { if (it.isOpen) 0 else 1 }.thenByDescending { it.effectiveTime })
        }
        return buildString {
            append("【你已获准记住的重要事件与约定】\n")
            ordered.take(MAX_EVENTS).forEach { event ->
                append("- ")
                append(event.title)
                append("（").append(LocalTimePrompt.dayLabel(event.effectiveTime, todayStart)).append("，")
                append(EventFollowUp.label(event.followUp))
                if (!event.outcome.isNullOrBlank()) append("，结果：${event.outcome.take(120)}")
                append("）")
                if (event.detail.isNotBlank()) append("：").append(event.detail.take(200))
                if (event.followUp == EventFollowUp.PENDING) append("（尚未确认结果；如与当前话题相关，可自然询问进展，不要反复追问）")
                append('\n')
            }
            append("注意：这些只是背景资料；不要编造用户没说过的事实，也不要把已解决或「不再提起」的事重新追问。")
        }.trimEnd()
    }

    /** 今日待办：只列未完成项；无日期项单独说明，已完成/归档不列入。 */
    fun todosPrompt(
        todos: List<TodoItem>,
        todayStart: Long,
        excludedIds: Set<String> = emptySet(),
    ): String {
        val active = todos.filter { it.status == TodoItemStatus.ACTIVE && it.id !in excludedIds }
        if (active.isEmpty()) return ""
        val dayMs = 24 * 60 * 60 * 1000L
        val today = active.filter { it.dueAt != null && it.dueAt in todayStart until todayStart + dayMs }
        val upcoming = active.filter { it.dueAt != null && it.dueAt >= todayStart + dayMs }.sortedBy { it.dueAt }
        val noDate = active.filter { it.dueAt == null }
        val doneCount = todos.count { it.status == TodoItemStatus.DONE }
        val archivedCount = todos.count { it.status == TodoItemStatus.ARCHIVED }
        return buildString {
            append("【本地待办（用户授权读取的当前状态）】\n")
            append("今天已到期且未完成：")
            if (today.isEmpty()) append("无\n") else {
                append(today.size).append(" 项\n")
                today.forEach { todo ->
                    append("- [ ] ").append(todo.title).append("（优先级").append(priorityLabel(todo.priority)).append("）\n")
                }
            }
            if (upcoming.isNotEmpty()) {
                append("之后到期（未完成）：\n")
                upcoming.take(MAX_TODOS).forEach { todo ->
                    append("- ").append(todo.title).append("（").append(LocalTimePrompt.dayLabel(todo.dueAt, todayStart, dayMs)).append("）\n")
                }
            }
            if (noDate.isNotEmpty()) {
                append("未设日期的待办（不与今天到期混同）：\n")
                noDate.take(MAX_TODOS).forEach { todo -> append("- ").append(todo.title).append('\n') }
            }
            append("已完成 $doneCount 项，已归档 $archivedCount 项（不再列入待办）。")
            append("请按用户本地日期理解「今天」；不要声称已替用户勾选或创建任务。")
        }.trimEnd()
    }

    /** 学习进度：先给统计，具体错题只在用户询问或本轮 focus 指向时附上。 */
    fun studyPrompt(
        attempts: List<StudyAttempt>,
        focus: RoleFocus? = null,
        excludedIds: Set<String> = emptySet(),
    ): String {
        val list = attempts.filter { it.id !in excludedIds }
        if (list.isEmpty()) return ""
        val overview = StudyStats.overview(list)
        val pending = list.filter { it.correct == null }
        return buildString {
            append("【本地学习进度（来自实际作答记录）】\n")
            append("共作答 ${overview.totalAttempts} 次，已判定 ${overview.judgedAttempts} 次")
            overview.accuracy?.let { append("，正确率 ${(it * 100).toInt()}%") } ?: append("（暂无已判定题目）")
            append("。\n")
            if (overview.weakTopics.isNotEmpty()) {
                append("薄弱点（建议复习）：").append(overview.weakTopics.joinToString("、")).append('\n')
            }
            overview.topics.take(6).forEach { topic ->
                append("- ").append(topic.topicTitle).append("：作答 ").append(topic.attempts).append(" 次")
                if (topic.judged > 0) append("，正确 ${topic.correct}/${topic.judged}") else append("，尚未判定")
                append('\n')
            }
            if (pending.isNotEmpty()) {
                append("尚未判定的题目（不计入正确率，不要当作错题）：")
                pending.take(3).forEach { attempt ->
                    append("\n- 「${attempt.topicTitle.ifBlank { "未分类" }}」${typeLabel(attempt.questionType)}：${attempt.question.take(80)}")
                }
                append('\n')
            }
            val showDetails = focus?.type == FocusType.WEAK_STUDY || focus?.type == FocusType.LAST_ANSWER
            if (showDetails) {
                val wrongs = if (focus?.targetId != null) {
                    list.filter { it.id == focus.targetId || it.topicTitle == focus.targetId }
                } else {
                    list.filter { it.correct == false }
                }
                if (wrongs.isNotEmpty()) {
                    append("本轮相关错题/记录：\n")
                    wrongs.take(MAX_ATTEMPTS).forEach { attempt ->
                        append("- 「${attempt.topicTitle.ifBlank { "未分类" }}」${typeLabel(attempt.questionType)}：${attempt.question.take(120)}；用户作答：${attempt.userAnswer.take(80)}")
                        if (attempt.correct == false && attempt.correctAnswer.isNotBlank()) append("；正确答案：${attempt.correctAnswer.take(80)}")
                        if (attempt.explanation.isNotBlank()) append("；解析：${attempt.explanation.take(100)}")
                        append('\n')
                    }
                }
            }
            append("统计只基于本地记录，不要编造正确率或能力等级；新一轮练习按薄弱点优先。")
        }.trimEnd()
    }

    fun planPrompt(plan: PlanItem?, excludedIds: Set<String> = emptySet()): String {
        if (plan == null || plan.id in excludedIds) return ""
        return buildString {
            append("【当前方案（").append(if (plan.isConfirmed) "已确认" else "草稿，尚未确认").append("，v").append(plan.version).append("）】\n")
            append("标题：").append(plan.title).append('\n')
            if (plan.constraints.isNotBlank()) append("约束：").append(plan.constraints.take(600)).append('\n')
            if (plan.content.isNotBlank()) append("方案内容：\n").append(plan.content.take(MAX_PLAN_CHARS)).append('\n')
            if (!plan.changeNote.isNullOrBlank()) append("最近变更：").append(plan.changeNote.take(200)).append('\n')
            append("调整方案时：基于当前稿计算新结果，保留用户锁定的项目；")
            append("用户确认前旧方案仍然有效，不要声称已经修改或保存。")
        }.trimEnd()
    }

    /** P6-02 统一入口：按范围、能力、单次排除与 focus 组合本轮资料。 */
    fun composeBundle(bundle: RoleContextBundle, todayStart: Long = ReminderTime.startOfDay(System.currentTimeMillis())): String {
        val parts = mutableListOf<String>()
        val enabled = bundle.enabledCapabilities
        val scope = bundle.scope
        val excluded = bundle.excludedIds

        if (bundle.timeText.isNotBlank()) parts += bundle.timeText

        if (bundle.tutorConfig != null && RoleCapabilityPolicy.canUse(enabled, CapabilityIds.STUDY_EXPLAIN) &&
            scope != ContextScope.TRIAL
        ) {
            tutorConfigPrompt(bundle.tutorConfig).takeIf { it.isNotBlank() }?.let { parts += it }
        }
        if (scope == ContextScope.PRIMARY && RoleCapabilityPolicy.canUse(enabled, CapabilityIds.COMPANION_IMPORTANT_EVENTS)) {
            shareableEventsPrompt(bundle.shareableEvents, todayStart, excluded, bundle.focus)
                .takeIf { it.isNotBlank() }?.let { parts += it }
        }
        if (scope == ContextScope.PRIMARY) {
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.LIFE_TODO) ||
                RoleCapabilityPolicy.canUse(enabled, CapabilityIds.LIFE_PLAN)
            ) {
                todosPrompt(bundle.todos, todayStart, excluded).takeIf { it.isNotBlank() }?.let { parts += it }
            }
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.LIFE_PLAN)) {
                planPrompt(bundle.activePlan, excluded).takeIf { it.isNotBlank() }?.let { parts += it }
            }
            if (RoleCapabilityPolicy.canUse(enabled, CapabilityIds.STUDY_PROGRESS) ||
                RoleCapabilityPolicy.canUse(enabled, CapabilityIds.STUDY_QUIZ)
            ) {
                studyPrompt(bundle.studyAttempts, bundle.focus, excluded).takeIf { it.isNotBlank() }?.let { parts += it }
            }
        }
        return parts.joinToString("\n\n")
    }

    /** 兼容旧调用：只看教学设置与可分享事件（主私聊语义）。 */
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

    private fun priorityLabel(priority: Int): String = when (priority) { 1 -> "高"; 3 -> "低"; else -> "中" }

    private fun typeLabel(type: String): String = when (type) {
        "SINGLE" -> "单选"
        "MULTI" -> "多选"
        "SHORT" -> "简答"
        else -> type
    }

    private object TodoItemStatus {
        const val ACTIVE = "ACTIVE"
        const val DONE = "DONE"
        const val ARCHIVED = "ARCHIVED"
    }
}
