package com.aichat.app.domain.card

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 卡片 payload / result 的规范化 JSON 编解码；解析失败返回 null，由调用方降级处理。 */
object CardCodec {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = false
    }

    fun encodeQuizPayload(payload: QuizChoicePayload): String = json.encodeToString(payload)

    fun decodeQuizPayload(raw: String): QuizChoicePayload? = runCatching {
        json.decodeFromString<QuizChoicePayload>(raw)
    }.getOrNull()

    fun encodeQuizMultiPayload(payload: QuizMultiChoicePayload): String = json.encodeToString(payload)

    fun decodeQuizMultiPayload(raw: String): QuizMultiChoicePayload? = runCatching {
        json.decodeFromString<QuizMultiChoicePayload>(raw)
    }.getOrNull()

    fun encodeQuizShortPayload(payload: QuizShortAnswerPayload): String = json.encodeToString(payload)

    fun decodeQuizShortPayload(raw: String): QuizShortAnswerPayload? = runCatching {
        json.decodeFromString<QuizShortAnswerPayload>(raw)
    }.getOrNull()

    fun encodeMoodPayload(payload: MoodCheckinPayload): String = json.encodeToString(payload)

    fun decodeMoodPayload(raw: String): MoodCheckinPayload? = runCatching {
        json.decodeFromString<MoodCheckinPayload>(raw)
    }.getOrNull()

    fun encodeEventPayload(payload: EventNotePayload): String = json.encodeToString(payload)

    fun decodeEventPayload(raw: String): EventNotePayload? = runCatching {
        json.decodeFromString<EventNotePayload>(raw)
    }.getOrNull()

    fun encodeTodoProposalPayload(payload: TodoProposalPayload): String = json.encodeToString(payload)

    fun decodeTodoProposalPayload(raw: String): TodoProposalPayload? = runCatching {
        json.decodeFromString<TodoProposalPayload>(raw)
    }.getOrNull()

    fun encodeReminderProposalPayload(payload: ReminderProposalPayload): String = json.encodeToString(payload)

    fun decodeReminderProposalPayload(raw: String): ReminderProposalPayload? = runCatching {
        json.decodeFromString<ReminderProposalPayload>(raw)
    }.getOrNull()

    fun encodeQuizResult(result: QuizResult): String = json.encodeToString(result)

    fun decodeQuizResult(raw: String?): QuizResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<QuizResult>(raw) }.getOrNull()
    }

    fun encodeQuizMultiResult(result: QuizMultiResult): String = json.encodeToString(result)

    fun decodeQuizMultiResult(raw: String?): QuizMultiResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<QuizMultiResult>(raw) }.getOrNull()
    }

    fun encodeQuizShortResult(result: QuizShortAnswerResult): String = json.encodeToString(result)

    fun decodeQuizShortResult(raw: String?): QuizShortAnswerResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<QuizShortAnswerResult>(raw) }.getOrNull()
    }

    fun encodeMoodResult(result: MoodCheckinResult): String = json.encodeToString(result)

    fun decodeMoodResult(raw: String?): MoodCheckinResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<MoodCheckinResult>(raw) }.getOrNull()
    }

    fun encodeEventResult(result: EventNoteResult): String = json.encodeToString(result)

    fun decodeEventResult(raw: String?): EventNoteResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<EventNoteResult>(raw) }.getOrNull()
    }

    fun encodeTodoProposalResult(result: TodoProposalResult): String = json.encodeToString(result)

    fun decodeTodoProposalResult(raw: String?): TodoProposalResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<TodoProposalResult>(raw) }.getOrNull()
    }

    fun encodeReminderProposalResult(result: ReminderProposalResult): String = json.encodeToString(result)

    fun decodeReminderProposalResult(raw: String?): ReminderProposalResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<ReminderProposalResult>(raw) }.getOrNull()
    }
}

/** 本地判分：纯函数，只根据卡片里校验过的答案键判断，不请求模型。 */
object QuizGrader {
    fun grade(payload: QuizChoicePayload, selectedIndex: Int, now: Long): QuizResult {
        val correct = selectedIndex == payload.correctIndex
        return QuizResult(
            selectedIndex = selectedIndex,
            correct = correct,
            correctIndex = payload.correctIndex,
            answeredAt = now,
        )
    }

    /** 多选题：选择集合与正确答案集合完全相同才算对（不扣分、不部分分）。 */
    fun gradeMulti(payload: QuizMultiChoicePayload, selectedIndices: Collection<Int>, now: Long): QuizMultiResult {
        val selected = selectedIndices.distinct().sorted()
        val correct = selected == payload.correctIndices.distinct().sorted()
        return QuizMultiResult(
            selectedIndices = selected,
            correct = correct,
            correctIndices = payload.correctIndices.distinct().sorted(),
            answeredAt = now,
        )
    }

    /** 简答题先记为待评估；用户可手动选 AI 评估或手动修正。 */
    fun gradeShort(answer: String, now: Long, source: String = "LOCAL", evaluatedCorrect: Boolean? = null): QuizShortAnswerResult =
        QuizShortAnswerResult(
            answer = answer.trim(),
            evaluatedCorrect = evaluatedCorrect,
            evaluationSource = source,
            answeredAt = now,
        )
}
