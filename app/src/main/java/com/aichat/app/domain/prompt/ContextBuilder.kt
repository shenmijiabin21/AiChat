package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.isUsableForContext

data class ContextResult(
    val messages: List<ChatMessage>,
    /** 被裁剪掉的历史条数；大于 0 时说明发生了裁剪。 */
    val droppedCount: Int,
    /** 是否用到了摘要。 */
    val usedSummary: Boolean = false,
    /** system 或当前输入超预算时被缩短。 */
    val shortenedSystem: Boolean = false,
    val shortenedUser: Boolean = false,
)

/**
 * 带 Token 预算的上下文组装：
 * system（人设 + 记忆 + 摘要）→ 最近历史 → 当前用户输入。
 * - 只发送摘要游标之后的原始有效历史（ERROR/INTERRUPTED 与默认 STOPPED 排除）；
 * - 超预算时从最旧的历史开始裁剪，不无条件保留第一条超预算历史；
 * - system / 当前输入超长时缩短，避免超出模型窗口。
 */
object ContextBuilder {

    const val DEFAULT_BUDGET_TOKENS = 6000

    private const val MIN_USER_TOKENS = 128
    private const val MIN_SYSTEM_TOKENS = 128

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
        summaryCursorId: String? = null,
        includeStopped: Boolean = false,
    ): ContextResult {
        val systemText = buildString {
            append(
                PromptBuilder.buildSystemPrompt(
                    friendSystemPrompt = friend.systemPrompt,
                    charName = friend.name,
                    userName = userName,
                    languageHint = languageHint,
                    persona = PersonaFields.compose(friend),
                )
            )
            if (memories.isNotEmpty()) {
                append("\n\n【关于用户的长期记忆】\n")
                memories.forEach { append("- ").append(it).append('\n') }
            }
            if (!summary.isNullOrBlank()) {
                append("\n\n【早期对话摘要】\n")
                append(summary)
            }
        }
        val usable = history
            .filter { it.activeVersion && MessageStatus.fromName(it.status).isUsableForContext(includeStopped) }
            .let { SummaryPlanner.afterCursor(it, summaryCursorId) { entity -> entity.id } }

        val budget = budgetTokens.coerceAtLeast(1)
        val fitted = fitSystemAndUser(systemText, userMessage, budget)

        val converted = usable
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
        var remainingTokens = fitted.remaining
        for (message in converted.asReversed()) {
            val cost = TokenEstimator.estimate(message)
            if (cost > remainingTokens) break
            kept.addFirst(message)
            remainingTokens -= cost
        }
        val result = mutableListOf<ChatMessage>()
        result += fitted.systemMessage
        result += kept
        result += fitted.currentUser
        return ContextResult(
            messages = result,
            droppedCount = history.size - kept.size,
            usedSummary = !summary.isNullOrBlank(),
            shortenedSystem = fitted.shortenedSystem,
            shortenedUser = fitted.shortenedUser,
        )
    }

    private data class Fitted(
        val systemMessage: ChatMessage,
        val currentUser: ChatMessage,
        val shortenedSystem: Boolean,
        val shortenedUser: Boolean,
        val remaining: Int,
    )

    /**
     * 优先保留当前输入（最多预算的一半），剩余给 system；两者超长时分别截断。
     */
    private fun fitSystemAndUser(systemText: String, userMessage: String, budget: Int): Fitted {
        val systemOverhead = TokenEstimator.MESSAGE_OVERHEAD
        val systemCost = TokenEstimator.estimate(systemText) + systemOverhead
        val userCost = TokenEstimator.estimate(userMessage) + TokenEstimator.MESSAGE_OVERHEAD
        if (systemCost + userCost <= budget) {
            return Fitted(
                ChatMessage.text(ChatRole.SYSTEM, systemText),
                ChatMessage.text(ChatRole.USER, userMessage),
                shortenedSystem = false,
                shortenedUser = false,
                remaining = budget - systemCost - userCost,
            )
        }
        // 输入最多占一半预算，至少 MIN_USER_TOKENS（预算极小时按剩余算）。
        val userBudget = (budget / 2).coerceAtLeast(MIN_USER_TOKENS).coerceAtMost(budget)
        val userText = if (userCost <= userBudget) userMessage else truncateText(userMessage, userBudget - TokenEstimator.MESSAGE_OVERHEAD)
        val userFinalCost = TokenEstimator.estimate(userText) + TokenEstimator.MESSAGE_OVERHEAD
        val systemBudget = (budget - userFinalCost).coerceAtLeast(MIN_SYSTEM_TOKENS.coerceAtMost(budget))
        val systemFinal = if (systemCost <= systemBudget) systemText else truncateText(systemText, systemBudget - systemOverhead)
        val remaining = (budget - userFinalCost - TokenEstimator.estimate(systemFinal) - systemOverhead).coerceAtLeast(0)
        return Fitted(
            ChatMessage.text(ChatRole.SYSTEM, systemFinal),
            ChatMessage.text(ChatRole.USER, userText),
            shortenedSystem = systemFinal != systemText,
            shortenedUser = userText != userMessage,
            remaining = remaining,
        )
    }

    /**
     * 按 Token 估算把文本截断到上限内：保留开头并追加省略标记。
     * 估算与 [TokenEstimator] 保持一致（中文 1 字 1 token，英文 4 字符 1 token）。
     */
    fun truncateText(text: String, maxTokens: Int): String {
        if (maxTokens <= 0) return ""
        if (TokenEstimator.estimate(text) <= maxTokens) return text
        val suffix = "…[内容过长已截断]"
        val suffixTokens = TokenEstimator.estimate(suffix)
        // 预算连省略标记都放不下时，直接按预算截开头，至少保留用户输入的开头部分。
        val budget = if (maxTokens <= suffixTokens) maxTokens else maxTokens - suffixTokens
        val sb = StringBuilder()
        var cjk = 0
        var other = 0
        for (ch in text) {
            val isCjk = ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF || ch.code in 0xF900..0xFAFF
            if (isCjk) {
                if (cjk + 1 + (other + 3) / 4 > budget) break
                cjk++
            } else {
                if (cjk + (other + 1 + 3) / 4 > budget) break
                other++
            }
            sb.append(ch)
        }
        return if (maxTokens <= suffixTokens) sb.toString() else sb.toString() + suffix
    }
}
