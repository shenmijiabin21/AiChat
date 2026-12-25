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

    fun encodeQuizResult(result: QuizResult): String = json.encodeToString(result)

    fun decodeQuizResult(raw: String?): QuizResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<QuizResult>(raw) }.getOrNull()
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
}
