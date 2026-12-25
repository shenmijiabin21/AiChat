package com.aichat.app.domain.card

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 校验通过、已规范化的卡片（payloadJson 只包含白名单字段）。 */
data class ValidatedCard(
    val type: String,
    val schemaVersion: Int,
    val payloadJson: String,
    val quiz: QuizChoicePayload? = null,
)

sealed interface CardValidation {
    data class Valid(val card: ValidatedCard) : CardValidation
    data class Invalid(val reason: String) : CardValidation
}

/**
 * 卡片校验（纯逻辑）：
 * - 类型必须在当前允许集合（来自用户为角色启用的能力，且不能是未知/规划中类型）；
 * - 版本不能过新；
 * - 字段类型、长度、选项数量与答案键必须合法；
 * - 只保留白名单字段并重新序列化，丢弃模型塞入的多余内容，限制 JSON 体积。
 */
object CardValidator {

    fun validate(
        type: String,
        schemaVersion: Int,
        payload: JsonElement?,
        allowedTypes: Set<String>,
    ): CardValidation {
        if (type.isBlank()) return CardValidation.Invalid("卡片类型为空")
        if (type !in allowedTypes) return CardValidation.Invalid("未启用的卡片类型：$type")
        if (schemaVersion < 1) return CardValidation.Invalid("卡片版本无效")
        if (schemaVersion > CardProtocol.SCHEMA_VERSION) return CardValidation.Invalid("卡片版本过新：$schemaVersion")
        val obj = payload as? JsonObject ?: return CardValidation.Invalid("卡片 payload 不是对象")
        return when (type) {
            CardProtocol.TYPE_QUIZ_CHOICE -> validateQuiz(obj)
            else -> CardValidation.Invalid("不支持的卡片类型：$type")
        }
    }

    private fun validateQuiz(obj: JsonObject): CardValidation {
        val question = (obj["question"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
        if (question.isEmpty()) return CardValidation.Invalid("题干为空")
        if (question.length > CardProtocol.MAX_QUESTION_CHARS) return CardValidation.Invalid("题干过长")

        val optionsArray = obj["options"] as? JsonArray ?: return CardValidation.Invalid("options 不是数组")
        if (optionsArray.size !in CardProtocol.MIN_OPTIONS..CardProtocol.MAX_OPTIONS) {
            return CardValidation.Invalid("选项数量需在 ${CardProtocol.MIN_OPTIONS}–${CardProtocol.MAX_OPTIONS} 之间")
        }
        val options = optionsArray.map { element ->
            val text = (element as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
            if (text.isEmpty() || text.length > CardProtocol.MAX_OPTION_CHARS) return CardValidation.Invalid("选项内容无效或过长")
            text
        }

        val correctIndex = (obj["correctIndex"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull
            ?: return CardValidation.Invalid("缺少有效的 correctIndex")
        if (correctIndex !in options.indices) return CardValidation.Invalid("correctIndex 超出选项范围")

        val explanation = (obj["explanation"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
        if (explanation.length > CardProtocol.MAX_EXPLANATION_CHARS) return CardValidation.Invalid("解析过长")
        val topic = (obj["topic"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
        if (topic.length > CardProtocol.MAX_TOPIC_CHARS) return CardValidation.Invalid("主题过长")

        val payload = QuizChoicePayload(
            question = question,
            options = options,
            correctIndex = correctIndex,
            explanation = explanation,
            topic = topic,
        )
        val normalized = CardCodec.encodeQuizPayload(payload)
        if (normalized.length > CardProtocol.MAX_PAYLOAD_CHARS) return CardValidation.Invalid("卡片内容过大")
        return CardValidation.Valid(
            ValidatedCard(
                type = CardProtocol.TYPE_QUIZ_CHOICE,
                schemaVersion = CardProtocol.SCHEMA_VERSION,
                payloadJson = normalized,
                quiz = payload,
            )
        )
    }
}
