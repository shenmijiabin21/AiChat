package com.aichat.app.domain.card

import kotlinx.serialization.Serializable

/** 卡片协议常量：版本化、类型白名单、体积与字段上限。 */
object CardProtocol {
    const val SCHEMA_VERSION = 1

    // v0.5.0：随堂选择题
    const val TYPE_QUIZ_CHOICE = "quiz_choice"
    // v0.6.0：陪伴（贴心朋友）
    const val TYPE_MOOD_CHECKIN = "mood_checkin"
    const val TYPE_EVENT_NOTE = "event_note"
    // v0.6.0：学习（辅导老师）
    const val TYPE_QUIZ_MULTI_CHOICE = "quiz_multi_choice"
    const val TYPE_QUIZ_SHORT_ANSWER = "quiz_short_answer"
    // v0.6.0：生活（生活管家）
    const val TYPE_TODO_PROPOSAL = "todo_proposal"
    const val TYPE_REMINDER_PROPOSAL = "reminder_proposal"

    /**
     * 模型输出卡片时使用的代码块语言标记：只接受显式标记为 aichat-card 的代码块，
     * 避免把普通回复里的 JSON 代码示例误当成可执行卡片。
     */
    const val FENCE_LABEL = "aichat-card"

    const val MAX_CARDS_PER_MESSAGE = 1
    const val MAX_PAYLOAD_CHARS = 8192

    // 题目/选项（quiz_choice / quiz_multi_choice / quiz_short_answer）
    const val MAX_QUESTION_CHARS = 300
    const val MAX_OPTION_CHARS = 200
    const val MIN_OPTIONS = 2
    const val MAX_OPTIONS = 6
    const val MAX_EXPLANATION_CHARS = 1000
    const val MAX_TOPIC_CHARS = 100
    const val MAX_SHORT_ANSWER_CHARS = 1000
    const val MAX_REFERENCE_ANSWER_CHARS = 1000

    // 陪伴（mood_checkin / event_note）
    const val MAX_MOOD_OPTIONS = 8
    const val MAX_MOOD_LABEL_CHARS = 20
    const val MAX_MOOD_NOTE_CHARS = 500
    const val MAX_EVENT_TITLE_CHARS = 60
    const val MAX_EVENT_DETAIL_CHARS = 1000

    // 生活（todo_proposal / reminder_proposal）
    const val MAX_TODO_TITLE_CHARS = 80
    const val MAX_TODO_DETAIL_CHARS = 1000
    const val MAX_TODO_PRIORITY = 3
    const val MAX_REMINDER_TITLE_CHARS = 80
    const val MAX_REMINDER_NOTE_CHARS = 500

    /** 卡片只有正文（无正文时用于会话预览）的占位文案。 */
    fun previewLabel(type: String): String = when (type) {
        TYPE_QUIZ_CHOICE, TYPE_QUIZ_MULTI_CHOICE, TYPE_QUIZ_SHORT_ANSWER -> "[随堂练习]"
        TYPE_MOOD_CHECKIN -> "[心情打卡]"
        TYPE_EVENT_NOTE -> "[重要回忆]"
        TYPE_TODO_PROPOSAL -> "[待办建议]"
        TYPE_REMINDER_PROPOSAL -> "[提醒建议]"
        else -> "[互动卡片]"
    }
}

object CardStates {
    const val PENDING = "PENDING"
    const val ANSWERED = "ANSWERED"
    /** 提案类卡片由用户确认创建后（或主动忽略后）进入终态。 */
    const val ACCEPTED = "ACCEPTED"
    const val DISMISSED = "DISMISSED"
}

data class MessageCard(
    val cardId: String,
    val messageId: String,
    val threadId: String,
    /** 卡片归属角色（创建该能力的 AI 好友）；决定能力门控与数据隔离。 */
    val ownerFriendId: String?,
    val type: String,
    val schemaVersion: Int = CardProtocol.SCHEMA_VERSION,
    val payloadJson: String,
    val state: String = CardStates.PENDING,
    val resultJson: String? = null,
    val businessRef: String? = null,
    val sourceActionId: String? = null,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
) {
    val isPending: Boolean get() = state == CardStates.PENDING
}

// ---- 学习 ----

@Serializable
data class QuizChoicePayload(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String = "",
    val topic: String = "",
)

@Serializable
data class QuizResult(
    val selectedIndex: Int,
    val correct: Boolean,
    val correctIndex: Int,
    val answeredAt: Long,
    val evaluationSource: String = "LOCAL",
)

/** 多选题：correctIndices 至少一个且都在选项范围内；本地判分要求完全正确。 */
@Serializable
data class QuizMultiChoicePayload(
    val question: String,
    val options: List<String>,
    val correctIndices: List<Int>,
    val explanation: String = "",
    val topic: String = "",
)

@Serializable
data class QuizMultiResult(
    val selectedIndices: List<Int>,
    val correct: Boolean,
    val correctIndices: List<Int>,
    val answeredAt: Long,
    val evaluationSource: String = "LOCAL",
)

@Serializable
data class QuizShortAnswerPayload(
    val question: String,
    val referenceAnswer: String = "",
    val explanation: String = "",
    val topic: String = "",
)

/** 简答题结果：用户答案 + 可选 AI 评估（标明来源，可手动修正）。 */
@Serializable
data class QuizShortAnswerResult(
    val answer: String,
    val evaluatedCorrect: Boolean? = null,
    /** LOCAL / AI / MANUAL（用户手动修正）。 */
    val evaluationSource: String = "LOCAL",
    val evaluationNote: String? = null,
    val answeredAt: Long,
)

// ---- 陪伴 ----

@Serializable
data class MoodCheckinPayload(
    val prompt: String = "今天的心情怎么样？",
    val options: List<String> = listOf("开心", "平静", "有点累", "难过"),
    val allowNote: Boolean = true,
)

@Serializable
data class MoodCheckinResult(
    val mood: String,
    val note: String? = null,
    val recordedAt: Long,
)

@Serializable
data class EventNotePayload(
    val title: String,
    val detail: String = "",
    /** 用户确认后是否允许作为上下文/记忆使用；默认不自动外发。 */
    val shareable: Boolean = false,
    /** 事件发生时的时间描述或毫秒时间（可选，由模型从上下文推断或用户填写）。 */
    val occurredAt: Long? = null,
)

@Serializable
data class EventNoteResult(
    val eventId: String? = null,
    val savedAt: Long,
    val accepted: Boolean = true,
)

// ---- 生活 ----

@Serializable
data class TodoProposalPayload(
    val title: String,
    val notes: String = "",
    /** 用户确认时可选填写到期时间（毫秒），模型不确定时留空。 */
    val suggestedDueAt: Long? = null,
    val priority: Int = 2,
)

@Serializable
data class TodoProposalResult(
    val todoId: String? = null,
    val accepted: Boolean,
    val handledAt: Long,
)

@Serializable
data class ReminderProposalPayload(
    val title: String,
    val note: String = "",
    /** 提醒时间；模型不确定时应留空，由用户填写。 */
    val suggestedAt: Long? = null,
    /** 仅作为展示：默认 false 表示模型自己未确定具体时间。 */
    val timeConfirmed: Boolean = false,
)

@Serializable
data class ReminderProposalResult(
    val reminderId: String? = null,
    val accepted: Boolean,
    val handledAt: Long,
)

/** 卡片动作执行结果（供界面提示与测试断言）。 */
sealed interface CardActionResult {
    /** 动作已成功执行并持久化。 */
    data class Success(val card: MessageCard) : CardActionResult
    /** 卡片已处理过（重复点击/页面重建/恢复后再次触发），不重复写入。 */
    data class AlreadyHandled(val card: MessageCard) : CardActionResult
    /** 当前不允许操作（能力已关闭、旧版本消息、来源消息删除或未完成）。 */
    data class ReadOnly(val reason: String) : CardActionResult
    /** 输入不合法或卡片不存在。 */
    data class Invalid(val message: String) : CardActionResult
}
