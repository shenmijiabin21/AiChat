package com.aichat.app.domain.role

import com.aichat.app.domain.model.GreetingPrompts
import com.aichat.app.domain.model.TutorConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 角色参数（老师配置、问候提示）属于 config，不包含任何私密业务记录。 */
@Serializable
data class RoleConfigBundle(
    val tutor: TutorConfigDto? = null,
    val greetingPrompts: List<String> = emptyList(),
)

@Serializable
data class TutorConfigDto(
    val subject: String = "",
    val difficulty: String = "适中",
    val heuristic: Boolean = true,
    val quizCount: Int = 3,
    val preferQuestionsOverAnswers: Boolean = true,
    val language: String = "",
)

/** 角色参数编解码：只包含可导出的配置，不含心情/学习/待办等私密数据。 */
object RoleConfigCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodeTutor(config: TutorConfig): String = json.encodeToString(config.toDto())

    fun decodeTutor(raw: String?): TutorConfig? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<TutorConfigDto>(raw) }.getOrNull()?.toDomain()
    }

    fun encodeGreeting(prompts: GreetingPrompts): String = json.encodeToString(prompts.prompts)

    fun decodeGreeting(raw: String?): GreetingPrompts {
        if (raw.isNullOrBlank()) return GreetingPrompts()
        val list = runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull().orEmpty()
        return GreetingPrompts(list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_GREETING_PROMPTS))
    }

    fun encodeBundle(bundle: RoleConfigBundle): String = json.encodeToString(bundle)

    fun decodeBundle(raw: String?): RoleConfigBundle? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<RoleConfigBundle>(raw) }.getOrNull()
    }

    /** 把 TutorConfig 复用为 RoleConfigBundle 的一部分。 */
    fun TutorConfig.toDto() = TutorConfigDto(
        subject = subject, difficulty = difficulty, heuristic = heuristic,
        quizCount = quizCount, preferQuestionsOverAnswers = preferQuestionsOverAnswers, language = language,
    )

    fun TutorConfigDto.toDomain() = TutorConfig.normalize(
        TutorConfig(
            subject = subject, difficulty = difficulty, heuristic = heuristic,
            quizCount = quizCount, preferQuestionsOverAnswers = preferQuestionsOverAnswers, language = language,
        )
    )

    const val MAX_GREETING_PROMPTS = 5
    const val MAX_GREETING_CHARS = 200
}
