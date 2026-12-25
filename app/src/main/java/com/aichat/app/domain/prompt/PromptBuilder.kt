package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity

/**
 * 提示词组装的基础函数；带 token 预算的完整上下文组装见 [ContextBuilder]。
 */
object PromptBuilder {

    fun buildSystemPrompt(
        friendSystemPrompt: String,
        charName: String,
        userName: String? = null,
        languageHint: String? = null,
        persona: String? = null,
    ): String {
        val parts = mutableListOf<String>()
        val userLine = buildString {
            if (!userName.isNullOrBlank()) append("用户昵称是「$userName」。")
            if (!languageHint.isNullOrBlank()) append("请用${languageHint}回复。")
        }
        if (userLine.isNotBlank()) parts += userLine
        if (!persona.isNullOrBlank()) {
            parts += persona.replace("{{char}}", charName).replace("{{user}}", userName ?: "用户")
        }
        if (friendSystemPrompt.isNotBlank()) {
            parts += friendSystemPrompt
                .replace("{{char}}", charName)
                .replace("{{user}}", userName ?: "用户")
        }
        if (parts.isEmpty()) parts += "你是一个乐于助人、友好的 AI 助手。"
        return parts.joinToString("\n\n")
    }

    fun trimHistory(history: List<MessageEntity>, maxMessages: Int): List<MessageEntity> {
        if (maxMessages <= 0) return emptyList()
        return if (history.size <= maxMessages) history else history.takeLast(maxMessages)
    }

    const val DEFAULT_MAX_HISTORY_MESSAGES = 40
}
