package com.aichat.app.domain.prompt

import com.aichat.app.data.local.AttachmentEntity
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ContentPart
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.isUsableForContext

/**
 * 群聊上下文组装（为成员 [speaker] 生成一条回复）：
 * - system：发言成员的人设 + 群聊说明 + 记忆/摘要；
 * - 历史：成员自己的发言为 assistant，其余（用户与其他成员）为 user 并带 `[昵称]` 前缀；
 *   相邻的 user 消息合并为一条，既减少轮次也满足 Anthropic 等严格交替的渠道；
 * - 末尾追加一条 user 的「轮到你了」提示，让模型以 [speaker] 身份发言。
 *
 * [history] 应包含本轮用户消息以及先前已回复成员的发言（按时间升序）。
 */
object GroupPromptBuilder {

    fun buildForMember(
        speaker: Friend,
        members: List<Friend>,
        history: List<MessageEntity>,
        summary: String? = null,
        memories: List<String> = emptyList(),
        userName: String? = null,
        languageHint: String? = null,
        budgetTokens: Int = ContextBuilder.DEFAULT_BUDGET_TOKENS,
        maxMessages: Int = PromptBuilder.DEFAULT_MAX_HISTORY_MESSAGES,
        summaryCursorId: String? = null,
        includeStopped: Boolean = false,
        historyAttachments: Map<String, List<AttachmentEntity>> = emptyMap(),
        historyImageLoader: HistoryImageLoader? = null,
        includeHistoryImages: Boolean = false,
        /** 当前这轮用户消息 id：其图片即使未开启历史图片也始终附带。 */
        currentImageMessageId: String? = null,
        /** 当前发言成员已启用且任务相关的能力说明（卡片协议等）；空串表示无。 */
        capabilityPrompt: String = "",
    ): ContextResult {
        val displayName = userName?.takeIf { it.isNotBlank() } ?: "用户"
        val friendsById = members.associateBy { it.id }
        val systemText = buildString {
            append(
                PromptBuilder.buildSystemPrompt(
                    friendSystemPrompt = speaker.systemPrompt,
                    charName = speaker.name,
                    userName = userName,
                    languageHint = languageHint,
                    persona = PersonaFields.compose(speaker),
                )
            )
            append("\n\n【群聊说明】\n")
            append("你正在一个多人群聊里，群成员有：")
            append(members.joinToString("、") { it.name })
            append("；另外还有用户「").append(displayName).append("」。")
            append("\n其他成员和用户的消息会以「[昵称] 内容」的格式出现；")
            append("请只以「").append(speaker.name).append("」的身份发言，不要代替其他成员说话，也不要重复别人说过的话。")
            append("回复尽量简洁自然，像在群里聊天。")
            if (memories.isNotEmpty()) {
                append("\n\n【关于用户的长期记忆】\n")
                memories.forEach { append("- ").append(it).append('\n') }
            }
            if (!summary.isNullOrBlank()) {
                append("\n\n【早期对话摘要】\n")
                append(summary)
            }
            if (capabilityPrompt.isNotBlank()) {
                append("\n\n").append(capabilityPrompt)
            }
        }
        val systemMessage = ChatMessage.text(ChatRole.SYSTEM, systemText)
        val turnPrompt = ChatMessage.text(ChatRole.USER, "轮到你了，请以「${speaker.name}」的身份发言。")
        var remaining = budgetTokens - TokenEstimator.estimate(systemMessage) - TokenEstimator.estimate(turnPrompt)

        val usable = history
            .filter { it.activeVersion && MessageStatus.fromName(it.status).isUsableForContext(includeStopped) }
            .let { SummaryPlanner.afterCursor(it, summaryCursorId) { entity -> entity.id } }
            .takeLast(maxMessages)

        // 从最新往旧累加预算，之后合并相邻同角色消息。
        val keptEntities = ArrayDeque<MessageEntity>()
        for (entity in usable.asReversed()) {
            val converted = toChatMessage(entity, speaker, friendsById, displayName, historyAttachments, historyImageLoader, includeHistoryImages, currentImageMessageId) ?: continue
            val cost = TokenEstimator.estimate(converted)
            if (keptEntities.isNotEmpty() && cost > remaining) break
            keptEntities.addFirst(entity)
            remaining -= cost
        }

        val merged = mutableListOf<ChatMessage>()
        keptEntities.forEach { entity ->
            val message = toChatMessage(entity, speaker, friendsById, displayName, historyAttachments, historyImageLoader, includeHistoryImages, currentImageMessageId) ?: return@forEach
            if (merged.isNotEmpty() && merged.last().role == message.role && message.role == ChatRole.USER) {
                merged[merged.lastIndex] = merge(merged.last(), message)
            } else {
                merged += message
            }
        }
        if (merged.isNotEmpty() && merged.first().role == ChatRole.ASSISTANT) {
            merged.add(0, ChatMessage.text(ChatRole.USER, "[群聊] （以上是之前的对话）"))
        }

        val result = mutableListOf<ChatMessage>()
        result += systemMessage
        result += merged
        result += turnPrompt
        val includedImages = result.sumOf { msg -> msg.parts.count { it is ContentPart.Image } }
        return ContextResult(
            messages = result,
            droppedCount = history.size - keptEntities.size,
            usedSummary = !summary.isNullOrBlank(),
            includedImageCount = includedImages,
            skippedImageCount = (historyAttachments.values.sumOf { it.size } - includedImages).coerceAtLeast(0),
        )
    }

    private fun toChatMessage(
        entity: MessageEntity,
        speaker: Friend,
        friendsById: Map<String, Friend>,
        userName: String,
        historyAttachments: Map<String, List<AttachmentEntity>>,
        historyImageLoader: HistoryImageLoader?,
        includeHistoryImages: Boolean,
        currentImageMessageId: String?,
    ): ChatMessage? {
        val attachments = historyAttachments[entity.id].orEmpty()
        val withImages = includeHistoryImages || entity.id == currentImageMessageId
        val images = if (withImages && historyImageLoader != null && attachments.isNotEmpty()) {
            attachments.mapNotNull { attachment -> historyImageLoader.load(attachment) }
        } else emptyList()
        return when (MessageSender.fromName(entity.senderType)) {
            MessageSender.USER -> MessageContentCodec.build(ChatRole.USER, "[$userName] ${entity.content}", images, includeImages = images.isNotEmpty())
            MessageSender.FRIEND -> {
                val senderId = entity.senderFriendId
                if (senderId == speaker.id) {
                    MessageContentCodec.build(ChatRole.ASSISTANT, entity.content, images, includeImages = images.isNotEmpty())
                } else {
                    val name = friendsById[senderId]?.name ?: "成员"
                    MessageContentCodec.build(ChatRole.USER, "[$name] ${entity.content}", images, includeImages = images.isNotEmpty())
                }
            }
            MessageSender.SYSTEM -> null
        }
    }

    private fun merge(a: ChatMessage, b: ChatMessage): ChatMessage {
        val first = a.parts.firstOrNull()
        val second = b.parts.firstOrNull()
        if (first is ContentPart.Text && a.parts.size == 1 && second is ContentPart.Text && b.parts.size == 1) {
            return ChatMessage.text(a.role, first.text + "\n" + second.text)
        }
        return ChatMessage(a.role, a.parts + listOf(ContentPart.Text("\n")) + b.parts)
    }
}
