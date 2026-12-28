package com.aichat.app.domain.prompt

import com.aichat.app.data.local.AttachmentEntity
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
    /** 实际附带进上下文的图片数量（用于提示历史图片是否已发送）。 */
    val includedImageCount: Int = 0,
    /** 因预算或策略被跳过的图片数量。 */
    val skippedImageCount: Int = 0,
)

/**
 * 历史消息图片读取器：把附件元数据转成可发送的字节内容；文件缺失时返回 null（跳过该图）。
 * 由调用方注入，便于单元测试不依赖 Android 文件系统。
 */
fun interface HistoryImageLoader {
    fun load(attachment: AttachmentEntity): MessageContentCodec.AttachmentBytes?
}

/**
 * 带 Token 预算的上下文组装：
 * system（人设 + 记忆 + 摘要）→ 最近历史 → 当前用户输入。
 * - 只发送摘要游标之后的原始有效历史（ERROR/INTERRUPTED 与默认 STOPPED 排除）；
 * - 超预算时从最旧的历史开始裁剪，不无条件保留第一条超预算历史；
 * - system / 当前输入超长时缩短，避免超出模型窗口；
 * - 图片消息：默认只有当前消息附带刚发送的图片；历史图片由 includeHistoryImages 控制，
 *   避免每次请求都重复上传历史图片产生额外费用。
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
        currentUserAttachments: List<MessageContentCodec.AttachmentBytes> = emptyList(),
        historyAttachments: Map<String, List<AttachmentEntity>> = emptyMap(),
        historyImageLoader: HistoryImageLoader? = null,
        includeHistoryImages: Boolean = false,
        /** 当前这轮用户消息 id：即使未开启历史图片，其自身图片也始终附带。 */
        currentImageMessageId: String? = null,
        /** 当前角色已启用且任务相关的能力说明（卡片协议等）；空串表示无。 */
        capabilityPrompt: String = "",
        /** 本轮角色资料（事件、方案、待办、学习进度等）；与能力协议分开，便于按优先级取舍。 */
        roleFactsPrompt: String = "",
    ): ContextResult {
        val systemSections = buildPrivateSections(
            friend = friend,
            memories = memories,
            summary = summary,
            userName = userName,
            languageHint = languageHint,
            capabilityPrompt = capabilityPrompt,
            roleFactsPrompt = roleFactsPrompt,
        )
        val systemText = systemSections.joinToString("\n\n") { it.text }
        val usable = history
            .filter { it.activeVersion && MessageStatus.fromName(it.status).isUsableForContext(includeStopped) }
            .let { SummaryPlanner.afterCursor(it, summaryCursorId) { entity -> entity.id } }

        val budget = budgetTokens.coerceAtLeast(1)
        val fitted = fitSystemAndUser(systemSections, systemText, userMessage, currentUserAttachments, budget)

        val converted = usable
            .takeLast(maxMessages)
            .mapNotNull { entity ->
                val attachments = historyAttachments[entity.id].orEmpty()
                val withImages = includeHistoryImages || entity.id == currentImageMessageId
                val images = if (withImages && historyImageLoader != null && attachments.isNotEmpty()) {
                    attachments.mapNotNull { attachment -> historyImageLoader.load(attachment) }
                } else emptyList()
                val role = when (MessageSender.fromName(entity.senderType)) {
                    MessageSender.USER -> ChatRole.USER
                    MessageSender.FRIEND -> ChatRole.ASSISTANT
                    MessageSender.SYSTEM -> return@mapNotNull null
                }
                MessageContentCodec.build(role, entity.content, images, includeImages = images.isNotEmpty())
            }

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
        val includedImages = result.sumOf { msg -> msg.parts.count { it is com.aichat.app.domain.model.ContentPart.Image } }
        val totalImages = currentUserAttachments.size + historyAttachments.values.sumOf { it.size }
        return ContextResult(
            messages = result,
            droppedCount = history.size - kept.size,
            usedSummary = !summary.isNullOrBlank(),
            shortenedSystem = fitted.shortenedSystem,
            shortenedUser = fitted.shortenedUser,
            includedImageCount = includedImages,
            skippedImageCount = (totalImages - includedImages).coerceAtLeast(0),
        )
    }

    private data class Fitted(
        val systemMessage: ChatMessage,
        val currentUser: ChatMessage,
        val shortenedSystem: Boolean,
        val shortenedUser: Boolean,
        val remaining: Int,
    )

    /** 人设分段：身份 / 表达 / 性格 / 背景；旧好友（无扩展资料）只产生身份段。 */
    private fun buildPrivateSections(
        friend: Friend,
        memories: List<String>,
        summary: String?,
        userName: String?,
        languageHint: String?,
        capabilityPrompt: String,
        roleFactsPrompt: String,
    ): List<PromptSection> {
        val persona = PersonaFields.composeSections(friend)
        val base = PromptBuilder.buildSystemPrompt(
            friendSystemPrompt = friend.systemPrompt,
            charName = friend.name,
            userName = userName,
            languageHint = languageHint,
            persona = null,
        )
        val sections = mutableListOf<PromptSection>()
        sections += PromptSection(
            PromptSectionKind.IDENTITY,
            listOf(base, persona.identity).filter { it.isNotBlank() }.joinToString("\n"),
        )
        if (persona.expression.isNotBlank()) sections += PromptSection(PromptSectionKind.EXPRESSION, persona.expression)
        if (persona.personality.isNotBlank()) sections += PromptSection(PromptSectionKind.PERSONALITY, persona.personality)
        if (persona.background.isNotBlank()) sections += PromptSection(PromptSectionKind.BACKGROUND, persona.background)
        if (memories.isNotEmpty()) {
            sections += PromptSection(
                PromptSectionKind.MEMORY,
                "【关于用户的长期记忆】\n" + memories.joinToString("\n") { "- $it" },
            )
        }
        if (!summary.isNullOrBlank()) {
            sections += PromptSection(PromptSectionKind.SUMMARY, "【早期对话摘要】\n$summary")
        }
        if (roleFactsPrompt.isNotBlank()) sections += PromptSection(PromptSectionKind.RUNTIME_FACTS, roleFactsPrompt)
        if (capabilityPrompt.isNotBlank()) sections += PromptSection(PromptSectionKind.CAPABILITY_PROTOCOL, capabilityPrompt)
        return sections
    }

    /**
     * 优先保留当前输入（含图片；最多预算的一半），剩余给 system；两者超长时分别截断。
     * 系统提示按优先级选择段落：身份与当前必要事实优先，记忆/摘要/背景依次让位，能力协议不截半。
     */
    private fun fitSystemAndUser(
        systemSections: List<PromptSection>,
        systemText: String,
        userMessage: String,
        currentUserAttachments: List<MessageContentCodec.AttachmentBytes>,
        budget: Int,
    ): Fitted {
        val systemOverhead = TokenEstimator.MESSAGE_OVERHEAD
        val systemCost = TokenEstimator.estimate(systemText) + systemOverhead
        val imageCost = currentUserAttachments.count { (it.bytes?.isNotEmpty() == true) } * TokenEstimator.IMAGE_TOKEN_COST
        val userCost = TokenEstimator.estimate(userMessage) + TokenEstimator.MESSAGE_OVERHEAD + imageCost
        val maxImageCost = (budget / 2).coerceAtLeast(0)
        val allowedImageCost = imageCost.coerceAtMost(maxImageCost)
        if (systemCost + userCost <= budget) {
            return Fitted(
                ChatMessage.text(ChatRole.SYSTEM, systemText),
                MessageContentCodec.build(ChatRole.USER, userMessage, currentUserAttachments, includeImages = true),
                shortenedSystem = false,
                shortenedUser = false,
                remaining = budget - systemCost - userCost,
            )
        }
        // 输入（含图片）最多占一半预算，至少 MIN_USER_TOKENS（预算极小时按剩余算）。
        val userBudget = (budget / 2).coerceAtLeast(MIN_USER_TOKENS).coerceAtMost(budget)
        val allowedImages = if (allowedImageCost <= userBudget) {
            // 图片在预算内尽量全部保留；超出时按剩余预算逐张携带。
            val maxByBudget = ((userBudget - TokenEstimator.MESSAGE_OVERHEAD) / TokenEstimator.IMAGE_TOKEN_COST).coerceAtLeast(0)
            currentUserAttachments.take(maxByBudget)
        } else emptyList()
        val keptImageCost = allowedImages.count { (it.bytes?.isNotEmpty() == true) } * TokenEstimator.IMAGE_TOKEN_COST
        val textBudget = (userBudget - keptImageCost - TokenEstimator.MESSAGE_OVERHEAD).coerceAtLeast(0)
        val userText = if (TokenEstimator.estimate(userMessage) <= textBudget) userMessage else truncateText(userMessage, textBudget)
        val userFinalCost = TokenEstimator.estimate(userText) + TokenEstimator.MESSAGE_OVERHEAD + keptImageCost
        val systemBudget = (budget - userFinalCost).coerceAtLeast(MIN_SYSTEM_TOKENS.coerceAtMost(budget))
        val compiled = SystemPromptCompiler.compile(systemSections, systemBudget - systemOverhead)
        val systemFinal = compiled.text.ifBlank { truncateText(systemText, systemBudget - systemOverhead) }
        val remaining = (budget - userFinalCost - TokenEstimator.estimate(systemFinal) - systemOverhead).coerceAtLeast(0)
        return Fitted(
            ChatMessage.text(ChatRole.SYSTEM, systemFinal),
            MessageContentCodec.build(ChatRole.USER, userText, allowedImages, includeImages = allowedImages.isNotEmpty()),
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
