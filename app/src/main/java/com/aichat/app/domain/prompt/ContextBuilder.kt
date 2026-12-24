package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.MessageSender

data class ContextResult(
    val messages: List<ChatMessage>,
    /** 被裁剪掉的历史条数；大于 0 时说明发生了裁剪。 */
    val droppedCount: Int,
    /** 是否用到了摘要。 */
    val usedSummary: Boolean,
)

/**
 * 带 Token 预算的上下文组装：
 * system（+ 已有摘要）→ 最近历史 → 当前用户输入。
 * 超出预算时从最旧的历史开始裁剪；system 与当前输入始终保留。
 */
object ContextBuilder {

    const val DEFAULT_BUDGET_TOKENS = 6000

    fun buildPrivate(
        friend: Friend,
        history: List<MessageEntity>,
        userMessage: String,
        summary: String? = null,
        memories: List<String> = emptyList(),
        userName: String? = null,
        languageHint: String? = null,
        budgetTokens: Int = DEFAULT_BUDGET_TOKENS,
        maxMessages: Int = PromptBuilder.DEFAULT_MAX_HISTORY_MESSAGES,
    ): ContextResult {
        val systemText = buildString {
            append(PromptBuilder.buildSystemPrompt(friend.systemPrompt, friend.name, userName, languageHint))
            if (memories.isNotEmpty()) {
                append("\n\n【关于用户的长期记忆】\n")
                memories.forEach { append("- ").append(it).append('\n') }
            }
            if (!summary.isNullOrBlank()) {
                append("\n\n【早期对话摘要】\n")
                append(summary)
            }
        }
        val systemMessage = ChatMessage.text(ChatRole.SYSTEM, systemText)
        val currentUser = ChatMessage.text(ChatRole.USER, userMessage)
        var remaining = budgetTokens - TokenEstimator.estimate(systemMessage) - TokenEstimator.estimate(currentUser)

        val converted = history
            .filter { it.status == "COMPLETE" || it.status == "STOPPED" }
            .mapNotNull { entity ->
                when (MessageSender.fromName(entity.senderType)) {
                    MessageSender.USER -> ChatMessage.text(ChatRole.USER, entity.content)
                    MessageSender.FRIEND -> ChatMessage.text(ChatRole.ASSISTANT, entity.content)
                    MessageSender.SYSTEM -> null
                }
            }
            .takeLast(maxMessages)

        // 从最新往旧累加，直到预算用完。
        val kept = ArrayDeque<ChatMessage>()
        for (message in converted.asReversed()) {
            val cost = TokenEstimator.estimate(message)
            if (kept.isNotEmpty() && cost > remaining) break
            kept.addFirst(message)
            remaining -= cost
        }
        val result = mutableListOf<ChatMessage>()
        result += systemMessage
        result += kept
        result += currentUser
        return ContextResult(
            messages = result,
            droppedCount = history.size - kept.size,
            usedSummary = !summary.isNullOrBlank(),
        )
    }
}
