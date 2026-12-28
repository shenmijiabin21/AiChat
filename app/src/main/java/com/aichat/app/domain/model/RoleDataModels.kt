package com.aichat.app.domain.model

/**
 * 角色专属业务数据（P4 / v0.6.0）：
 * 这些数据由用户在聊天中对卡片/面板确认后写入本地，默认仅归属创建它的好友，不自动进入长期记忆或上下文。
 */

/** 贴心朋友：用户确认的心情日记（按日期查看/修改/删除，私密）。 */
data class MoodEntry(
    val id: String,
    val ownerFriendId: String,
    val mood: String,
    val note: String? = null,
    /** 用户选择的心情日期（本地日，毫秒时间戳的当天零点）。 */
    val entryDate: Long,
    val createdAt: Long,
    val updatedAt: Long,
    /** 来源消息/卡片（用于追溯，不用于自动重放）。 */
    val sourceMessageId: String? = null,
)

/** 贴心朋友：用户确认的重要事件/回忆，可逐条选择是否允许进入上下文。 */
data class ImportantEvent(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val detail: String = "",
    /** 是否允许作为上下文注入；默认 false，用户可在面板或保存时开启。 */
    val shareable: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceMessageId: String? = null,
    /** 事件实际发生/约定时间（可空则用 createdAt）。 */
    val occurredAt: Long? = null,
    /** 后续进展或结果（用户补充）。 */
    val outcome: String? = null,
    /** 跟进状态：pending / done / revisit / dropped。 */
    val followUp: String = EventFollowUp.PENDING,
    /** 最近一次被问及结果的时间（避免重复追问）。 */
    val askedAt: Long? = null,
) {
    val isOpen: Boolean get() = followUp == EventFollowUp.PENDING || followUp == EventFollowUp.REVISIT
    /** 展示/提示词用的发生时间（无则回退到创建时间）。 */
    val effectiveTime: Long get() = occurredAt?.takeIf { it > 0 } ?: createdAt
}

object EventFollowUp {
    const val PENDING = "pending"
    const val DONE = "done"
    const val REVISIT = "revisit"
    const val DROPPED = "dropped"

    val options: List<Pair<String, String>> = listOf(
        PENDING to "待跟进",
        DONE to "已解决",
        REVISIT to "稍后再聊",
        DROPPED to "不再提起",
    )

    fun label(value: String): String = options.firstOrNull { it.first == value }?.second ?: value

    fun normalize(value: String?): String =
        options.firstOrNull { it.first == value }?.first ?: PENDING
}

/** 生活/旅行规划方案：区分草稿与已确认稿，记录版本与变更摘要；由用户确认后写入。 */
data class PlanItem(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val constraints: String = "",
    val content: String = "",
    val state: String = PlanState.DRAFT,
    val version: Int = 1,
    val changeNote: String? = null,
    val history: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceMessageId: String? = null,
) {
    val isConfirmed: Boolean get() = state == PlanState.CONFIRMED
}

object PlanState {
    const val DRAFT = "DRAFT"
    const val CONFIRMED = "CONFIRMED"

    fun label(value: String): String = if (value == CONFIRMED) "已确认" else "草稿"
}

/** 辅导老师：学习主题（按好友隔离，用于进度统计与薄弱点）。 */
data class StudyTopic(
    val id: String,
    val ownerFriendId: String,
    val subject: String = "",
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 辅导老师：每次答题尝试（不覆盖错误答案为正确，原样记录）。 */
data class StudyAttempt(
    val id: String,
    val ownerFriendId: String,
    val topicId: String?,
    val topicTitle: String = "",
    /** SINGLE / MULTI / SHORT。 */
    val questionType: String,
    val question: String,
    val userAnswer: String,
    val correct: Boolean? = null,
    val correctAnswer: String = "",
    val explanation: String = "",
    /** LOCAL（本地客观判分）/ AI（模型评估，可能出错）/ MANUAL（用户修正）。 */
    val evaluationSource: String = "LOCAL",
    val createdAt: Long,
    val sourceMessageId: String? = null,
)

/** 生活管家：本地待办（确认后才创建；可编辑、勾选、归档、删除）。 */
data class TodoItem(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val notes: String = "",
    /** ACTIVE / DONE / ARCHIVED。 */
    val status: String = TodoStatus.ACTIVE,
    val priority: Int = 2,
    /** 可选到期时间（本地毫秒时间戳）；null 表示不设。 */
    val dueAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val sourceMessageId: String? = null,
    /** 关联提醒 id（可选）。 */
    val reminderId: String? = null,
) {
    val isDone: Boolean get() = status == TodoStatus.DONE
    val isArchived: Boolean get() = status == TodoStatus.ARCHIVED
}

object TodoStatus {
    const val ACTIVE = "ACTIVE"
    const val DONE = "DONE"
    const val ARCHIVED = "ARCHIVED"
}

/** 生活管家：本地提醒（非精确调度，受系统后台限制；时间由用户确认）。 */
data class Reminder(
    val id: String,
    val ownerFriendId: String,
    val title: String,
    val note: String = "",
    /** 提醒时间（本地毫秒时间戳）；到点后尽力调度系统通知。 */
    val remindAt: Long,
    /** 用户本地时区 id（如 Asia/Shanghai）；时区变化时可重排。 */
    val timeZone: String = "",
    /** SCHEDULED / FIRED / CANCELLED / DONE。 */
    val status: String = ReminderStatus.SCHEDULED,
    /** 调度状态：PENDING（待调度）/ SCHEDULED（已排程）/ MISSED（错过）。 */
    val scheduleState: String = ReminderScheduleState.SCHEDULED,
    val createdAt: Long,
    val updatedAt: Long,
    val firedAt: Long? = null,
    val sourceMessageId: String? = null,
)

object ReminderStatus {
    const val SCHEDULED = "SCHEDULED"
    const val FIRED = "FIRED"
    const val CANCELLED = "CANCELLED"
    const val DONE = "DONE"
}

object ReminderScheduleState {
    const val SCHEDULED = "SCHEDULED"
    const val PENDING = "PENDING"
    const val MISSED = "MISSED"
}

/** 贴心朋友：用户自行设置的本地问候提示（只填入输入框，不自动发送、不调用模型）。 */
data class GreetingPrompts(
    val prompts: List<String> = emptyList(),
)

/** 辅导老师：角色教学配置（按好友保存，可导出配置但非私密记录）。 */
data class TutorConfig(
    val subject: String = "",
    val difficulty: String = "适中",
    /** 启发式先提问（true）或直接详细讲解（false）。 */
    val heuristic: Boolean = true,
    /** 一次建议练习的题量（1-5）。 */
    val quizCount: Int = 3,
    val preferQuestionsOverAnswers: Boolean = true,
    val language: String = "",
) {
    companion object {
        val DIFFICULTY_OPTIONS = listOf("入门", "适中", "进阶")
        const val MIN_QUIZ_COUNT = 1
        const val MAX_QUIZ_COUNT = 5

        fun normalize(config: TutorConfig): TutorConfig = config.copy(
            subject = config.subject.trim().take(60),
            difficulty = config.difficulty.takeIf { it in DIFFICULTY_OPTIONS } ?: "适中",
            quizCount = config.quizCount.coerceIn(MIN_QUIZ_COUNT, MAX_QUIZ_COUNT),
            language = config.language.trim().take(30),
        )
    }
}
