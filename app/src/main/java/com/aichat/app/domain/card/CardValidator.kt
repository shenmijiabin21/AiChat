package com.aichat.app.domain.card

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** 校验通过、已规范化的卡片（payloadJson 只包含白名单字段）。 */
data class ValidatedCard(
    val type: String,
    val schemaVersion: Int,
    val payloadJson: String,
    val quiz: QuizChoicePayload? = null,
    val quizMulti: QuizMultiChoicePayload? = null,
    val quizShort: QuizShortAnswerPayload? = null,
    val mood: MoodCheckinPayload? = null,
    val event: EventNotePayload? = null,
    val todo: TodoProposalPayload? = null,
    val reminder: ReminderProposalPayload? = null,
)

sealed interface CardValidation {
    data class Valid(val card: ValidatedCard) : CardValidation
    data class Invalid(val reason: String) : CardValidation
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull

private fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.longOrNull

private fun JsonObject.bool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull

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
            CardProtocol.TYPE_QUIZ_MULTI_CHOICE -> validateQuizMulti(obj)
            CardProtocol.TYPE_QUIZ_SHORT_ANSWER -> validateQuizShort(obj)
            CardProtocol.TYPE_MOOD_CHECKIN -> validateMood(obj)
            CardProtocol.TYPE_EVENT_NOTE -> validateEvent(obj)
            CardProtocol.TYPE_TODO_PROPOSAL -> validateTodoProposal(obj)
            CardProtocol.TYPE_REMINDER_PROPOSAL -> validateReminderProposal(obj)
            else -> CardValidation.Invalid("不支持的卡片类型：$type")
        }
    }

    private data class Options(val options: List<String>)

    private fun parseOptions(obj: JsonObject, label: String = "选项"): Pair<Options?, String?> {
        val array = obj["options"] as? JsonArray ?: return null to "${label}不是数组"
        if (array.size !in CardProtocol.MIN_OPTIONS..CardProtocol.MAX_OPTIONS) {
            return null to "${label}数量需在 ${CardProtocol.MIN_OPTIONS}–${CardProtocol.MAX_OPTIONS} 之间"
        }
        val options = array.map { element ->
            val text = (element as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
            if (text.isEmpty() || text.length > CardProtocol.MAX_OPTION_CHARS) return null to "${label}内容无效或过长"
            text
        }
        return Options(options) to null
    }

    private fun parseQuestion(obj: JsonObject): Pair<String?, String?> {
        val question = obj.str("question")?.trim().orEmpty()
        if (question.isEmpty()) return null to "题干为空"
        if (question.length > CardProtocol.MAX_QUESTION_CHARS) return null to "题干过长"
        return question to null
    }

    private fun parseExplanationAndTopic(obj: JsonObject): Pair<Pair<String, String>?, String?> {
        val explanation = obj.str("explanation")?.trim().orEmpty()
        if (explanation.length > CardProtocol.MAX_EXPLANATION_CHARS) return null to "解析过长"
        val topic = obj.str("topic")?.trim().orEmpty()
        if (topic.length > CardProtocol.MAX_TOPIC_CHARS) return null to "主题过长"
        return (explanation to topic) to null
    }

    private fun normalize(type: String, payloadJson: String, build: () -> ValidatedCard): CardValidation {
        if (payloadJson.length > CardProtocol.MAX_PAYLOAD_CHARS) return CardValidation.Invalid("卡片内容过大")
        return CardValidation.Valid(build())
    }

    private fun validateQuiz(obj: JsonObject): CardValidation {
        val (question, err) = parseQuestion(obj); if (question == null) return CardValidation.Invalid(err!!)
        val (options, err2) = parseOptions(obj); if (options == null) return CardValidation.Invalid(err2!!)
        val correctIndex = obj.int("correctIndex") ?: return CardValidation.Invalid("缺少有效的 correctIndex")
        if (correctIndex !in options.options.indices) return CardValidation.Invalid("correctIndex 超出选项范围")
        val (ex, err3) = parseExplanationAndTopic(obj); if (ex == null) return CardValidation.Invalid(err3!!)
        val payload = QuizChoicePayload(question, options.options, correctIndex, ex.first, ex.second)
        val normalized = CardCodec.encodeQuizPayload(payload)
        return normalize(CardProtocol.TYPE_QUIZ_CHOICE, normalized) {
            ValidatedCard(CardProtocol.TYPE_QUIZ_CHOICE, CardProtocol.SCHEMA_VERSION, normalized, quiz = payload)
        }
    }

    private fun validateQuizMulti(obj: JsonObject): CardValidation {
        val (question, err) = parseQuestion(obj); if (question == null) return CardValidation.Invalid(err!!)
        val (options, err2) = parseOptions(obj); if (options == null) return CardValidation.Invalid(err2!!)
        val indicesArray = obj["correctIndices"] as? JsonArray
            ?: return CardValidation.Invalid("缺少正确选项集合 correctIndices")
        val raw = indicesArray.map { (it as? JsonPrimitive)?.intOrNull }
        if (raw.any { it == null }) return CardValidation.Invalid("correctIndices 含非数字")
        val indices = raw.filterNotNull().distinct().sorted()
        if (indices.isEmpty()) return CardValidation.Invalid("correctIndices 不能为空")
        if (indices.any { it !in options.options.indices }) return CardValidation.Invalid("correctIndices 超出选项范围")
        val (ex, err3) = parseExplanationAndTopic(obj); if (ex == null) return CardValidation.Invalid(err3!!)
        val payload = QuizMultiChoicePayload(question, options.options, indices, ex.first, ex.second)
        val normalized = CardCodec.encodeQuizMultiPayload(payload)
        return normalize(CardProtocol.TYPE_QUIZ_MULTI_CHOICE, normalized) {
            ValidatedCard(CardProtocol.TYPE_QUIZ_MULTI_CHOICE, CardProtocol.SCHEMA_VERSION, normalized, quizMulti = payload)
        }
    }

    private fun validateQuizShort(obj: JsonObject): CardValidation {
        val (question, err) = parseQuestion(obj); if (question == null) return CardValidation.Invalid(err!!)
        val reference = obj.str("referenceAnswer")?.trim().orEmpty()
        if (reference.length > CardProtocol.MAX_REFERENCE_ANSWER_CHARS) return CardValidation.Invalid("参考答案过长")
        val (ex, err3) = parseExplanationAndTopic(obj); if (ex == null) return CardValidation.Invalid(err3!!)
        val payload = QuizShortAnswerPayload(question, reference, ex.first, ex.second)
        val normalized = CardCodec.encodeQuizShortPayload(payload)
        return normalize(CardProtocol.TYPE_QUIZ_SHORT_ANSWER, normalized) {
            ValidatedCard(CardProtocol.TYPE_QUIZ_SHORT_ANSWER, CardProtocol.SCHEMA_VERSION, normalized, quizShort = payload)
        }
    }

    private fun validateMood(obj: JsonObject): CardValidation {
        val prompt = obj.str("prompt")?.trim()?.takeIf { it.isNotEmpty() } ?: "今天的心情怎么样？"
        if (prompt.length > 120) return CardValidation.Invalid("提示过长")
        val options = when (val arr = obj["options"]) {
            null, is JsonNull -> listOf("开心", "平静", "有点累", "难过")
            is JsonArray -> {
                if (arr.size !in 2..CardProtocol.MAX_MOOD_OPTIONS) return CardValidation.Invalid("心情选项数量需在 2–${CardProtocol.MAX_MOOD_OPTIONS} 之间")
                arr.map { element ->
                    val text = (element as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
                    if (text.isEmpty() || text.length > CardProtocol.MAX_MOOD_LABEL_CHARS) return CardValidation.Invalid("心情选项无效或过长")
                    text
                }
            }
            else -> return CardValidation.Invalid("options 不是数组")
        }
        val allowNote = obj.bool("allowNote") ?: true
        val payload = MoodCheckinPayload(prompt, options, allowNote)
        val normalized = CardCodec.encodeMoodPayload(payload)
        return normalize(CardProtocol.TYPE_MOOD_CHECKIN, normalized) {
            ValidatedCard(CardProtocol.TYPE_MOOD_CHECKIN, CardProtocol.SCHEMA_VERSION, normalized, mood = payload)
        }
    }

    private fun validateEvent(obj: JsonObject): CardValidation {
        val title = obj.str("title")?.trim().orEmpty()
        if (title.isEmpty()) return CardValidation.Invalid("事件标题为空")
        if (title.length > CardProtocol.MAX_EVENT_TITLE_CHARS) return CardValidation.Invalid("事件标题过长")
        val detail = obj.str("detail")?.trim().orEmpty()
        if (detail.length > CardProtocol.MAX_EVENT_DETAIL_CHARS) return CardValidation.Invalid("事件详情过长")
        val shareable = obj.bool("shareable") ?: false
        val occurredAt = obj.long("occurredAt")?.takeIf { it > 0 }
        val payload = EventNotePayload(title, detail, shareable, occurredAt)
        val normalized = CardCodec.encodeEventPayload(payload)
        return normalize(CardProtocol.TYPE_EVENT_NOTE, normalized) {
            ValidatedCard(CardProtocol.TYPE_EVENT_NOTE, CardProtocol.SCHEMA_VERSION, normalized, event = payload)
        }
    }

    private fun validateTodoProposal(obj: JsonObject): CardValidation {
        val title = obj.str("title")?.trim().orEmpty()
        if (title.isEmpty()) return CardValidation.Invalid("待办标题为空")
        if (title.length > CardProtocol.MAX_TODO_TITLE_CHARS) return CardValidation.Invalid("待办标题过长")
        val notes = obj.str("notes")?.trim().orEmpty()
        if (notes.length > CardProtocol.MAX_TODO_DETAIL_CHARS) return CardValidation.Invalid("待办描述过长")
        val dueAt = obj.long("suggestedDueAt")?.takeIf { it > 0 }
        val priority = (obj.int("priority") ?: 2).coerceIn(1, CardProtocol.MAX_TODO_PRIORITY)
        val payload = TodoProposalPayload(title, notes, dueAt, priority)
        val normalized = CardCodec.encodeTodoProposalPayload(payload)
        return normalize(CardProtocol.TYPE_TODO_PROPOSAL, normalized) {
            ValidatedCard(CardProtocol.TYPE_TODO_PROPOSAL, CardProtocol.SCHEMA_VERSION, normalized, todo = payload)
        }
    }

    private fun validateReminderProposal(obj: JsonObject): CardValidation {
        val title = obj.str("title")?.trim().orEmpty()
        if (title.isEmpty()) return CardValidation.Invalid("提醒内容为空")
        if (title.length > CardProtocol.MAX_REMINDER_TITLE_CHARS) return CardValidation.Invalid("提醒内容过长")
        val note = obj.str("note")?.trim().orEmpty()
        if (note.length > CardProtocol.MAX_REMINDER_NOTE_CHARS) return CardValidation.Invalid("提醒备注过长")
        val at = obj.long("suggestedAt")?.takeIf { it > 0 }
        // 模型必须明确给出时间才声称已确定；null 由用户填写。
        val confirmed = at != null && (obj.bool("timeConfirmed") ?: false)
        val payload = ReminderProposalPayload(title, note, at, confirmed)
        val normalized = CardCodec.encodeReminderProposalPayload(payload)
        return normalize(CardProtocol.TYPE_REMINDER_PROPOSAL, normalized) {
            ValidatedCard(CardProtocol.TYPE_REMINDER_PROPOSAL, CardProtocol.SCHEMA_VERSION, normalized, reminder = payload)
        }
    }
}
