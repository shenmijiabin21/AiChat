package com.aichat.app.domain.voice

import com.aichat.app.domain.model.Friend

/**
 * 角色专属声音参数：语言、音色、语速、是否自动朗读。
 * 这里只描述期望，具体由 [TtsProvider] 实现（系统 TTS 或未来接第三方/本地引擎）。
 */
data class VoiceProfile(
    val language: String? = null,
    val voiceName: String? = null,
    val rate: Float? = null,
    val autoRead: Boolean = false,
) {
    companion object {
        fun fromFriend(friend: Friend): VoiceProfile = VoiceProfile(
            language = friend.ttsLanguage,
            voiceName = friend.ttsVoice,
            rate = friend.ttsRate,
            autoRead = friend.autoRead,
        )

        const val DEFAULT_RATE = 1.0f
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f

        val LANGUAGE_OPTIONS: List<Pair<String, String>> = listOf(
            "" to "跟随系统",
            "zh-CN" to "中文（普通话）",
            "zh-TW" to "中文（台湾）",
            "yue-HK" to "粤语",
            "en-US" to "英语（美式）",
            "ja-JP" to "日语",
            "ko-KR" to "韩语",
        )
    }

    fun effectiveRate(): Float = (rate ?: DEFAULT_RATE).coerceIn(MIN_RATE, MAX_RATE)
}

/** TTS 引擎抽象：便于替换系统实现或做单元测试。 */
interface TtsProvider {
    suspend fun speak(text: String, profile: VoiceProfile): TtsResult
    fun stop()
    fun release()
    val isSpeaking: Boolean
}

sealed interface TtsResult {
    data object Started : TtsResult
    data class Unavailable(val reason: String) : TtsResult
    data class Failed(val message: String) : TtsResult
}

/** STT 引擎抽象：默认由系统 SpeechRecognizer 实现，失败时回退键盘输入。 */
interface SttProvider {
    /** 开始一次识别，返回最终文本（可能为空串表示没识别到）。 */
    suspend fun listen(): SttResult
    fun cancel()
    fun release()
}

sealed interface SttResult {
    data class Success(val text: String) : SttResult
    data class Unavailable(val reason: String) : SttResult
    data class Failed(val message: String) : SttResult
    data object Cancelled : SttResult
}

/** 语音文本清洗：朗读前去掉 Markdown 标记与代码块，避免 TTS 读出符号。纯逻辑便于单测。 */
object SpeechTextSanitizer {
    private val codeBlock = Regex("```[\\s\\S]*?```")
    private val inlineCode = Regex("`([^`]*)`")
    private val image = Regex("!\\[([^\\]]*)]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val heading = Regex("(?m)^#{1,6}\\s*")
    private val bullet = Regex("(?m)^\\s*[-*+]\\s+")
    private val quote = Regex("(?m)^>\\s?")
    private val emphasis = Regex("[*_~]+")
    private val whitespace = Regex("\\s+")

    fun sanitize(markdown: String, maxChars: Int = 4000): String {
        if (markdown.isBlank()) return ""
        var text = markdown
        text = codeBlock.replace(text, "（代码内容已省略）")
        text = image.replace(text, "$1")
        text = link.replace(text, "$1")
        text = inlineCode.replace(text, "$1")
        text = heading.replace(text, "")
        text = bullet.replace(text, "")
        text = quote.replace(text, "")
        text = emphasis.replace(text, "")
        text = text.replace(Regex("[#>*_`|]"), "")
        text = whitespace.replace(text.trim(), " ")
        return if (text.length > maxChars) text.take(maxChars) else text
    }
}
