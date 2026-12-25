package com.aichat.app.domain.card

import kotlinx.serialization.Serializable

/** 卡片协议常量：版本化、类型白名单、体积与字段上限。 */
object CardProtocol {
    const val SCHEMA_VERSION = 1
    const val TYPE_QUIZ_CHOICE = "quiz_choice"

    /**
     * 模型输出卡片时使用的代码块语言标记：只接受显式标记为 aichat-card 的代码块，
     * 避免把普通回复里的 JSON 代码示例误当成可执行卡片。
     */
    const val FENCE_LABEL = "aichat-card"

    const val MAX_CARDS_PER_MESSAGE = 1
    const val MAX_PAYLOAD_CHARS = 8192
    const val MAX_QUESTION_CHARS = 300
    const val MAX_OPTION_CHARS = 200
    const val MIN_OPTIONS = 2
    const val MAX_OPTIONS = 6
    const val MAX_EXPLANATION_CHARS = 1000
    const val MAX_TOPIC_CHARS = 100

    /** 卡片只有正文（无正文时用于会话预览）的占位文案。 */
    fun previewLabel(type: String): String = when (type) {
        TYPE_QUIZ_CHOICE -> "[随堂练习]"
        else -> "[互动卡片]"
    }
}

object CardStates {
    const val PENDING = "PENDING"
    const val ANSWERED = "ANSWERED"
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
