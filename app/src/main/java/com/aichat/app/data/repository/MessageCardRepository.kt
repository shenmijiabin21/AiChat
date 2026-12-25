package com.aichat.app.data.repository

import com.aichat.app.data.local.CardActionReceiptDao
import com.aichat.app.data.local.CardActionReceiptEntity
import com.aichat.app.data.local.MessageCardDao
import com.aichat.app.data.local.MessageCardEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.TransactionRunner
import com.aichat.app.domain.card.CardActionResult
import com.aichat.app.domain.card.CardCodec
import com.aichat.app.domain.card.CardProtocol
import com.aichat.app.domain.card.CardStates
import com.aichat.app.domain.card.MessageCard
import com.aichat.app.domain.card.QuizGrader
import com.aichat.app.domain.card.QuizResult
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 互动卡片持久化与动作分发：
 * - 卡片只在消息完成（COMPLETE）后写入，随 messageId 与消息版本绑定；
 * - 有副作用的动作（提交选择题答案等）带唯一 actionId，事务内落回执 + 原子状态迁移，重复点击/重建/重试不重复生效；
 * - 旧版本消息、已关闭能力、已处理卡片均只读；备份恢复不会自动重放任何动作。
 */
@Singleton
class MessageCardRepository @Inject constructor(
    private val cardDao: MessageCardDao,
    private val receiptDao: CardActionReceiptDao,
    private val messageDao: MessageDao,
    private val capabilityRepository: RoleCapabilityRepository,
    private val tx: TransactionRunner,
) {
    fun cardsForThread(threadId: String): Flow<Map<String, List<MessageCard>>> =
        cardDao.observeByThread(threadId).map { list ->
            list.map { it.toDomain() }.groupBy { it.messageId }
        }

    suspend fun cardsForMessages(messageIds: Collection<String>): Map<String, List<MessageCard>> {
        if (messageIds.isEmpty()) return emptyMap()
        return cardDao.listByMessages(messageIds.toList()).map { it.toDomain() }.groupBy { it.messageId }
    }

    /**
     * 消息进入 COMPLETE 终态后调用：解析受控代码块、校验并按当前启用能力保存卡片。
     * 返回清理后的正文（卡片代码块已移除）；非法/未启用/无正文解析等情况直接返回原文或清理后文本，
     * 由调用方决定是否写回消息正文。不会写入任何未经校验的内容。
     */
    suspend fun ingestFromAssistantMessage(
        messageId: String,
        rawContent: String,
        ownerFriendId: String?,
    ): String {
        val msg = messageDao.findById(messageId) ?: return rawContent
        val enabled = ownerFriendId?.let { capabilityRepository.enabledFor(it) } ?: RoleCapabilityPolicy.legacyEnabled()
        val allowedTypes = RoleCapabilityPolicy.allowedCardTypes(enabled)
        val extraction = com.aichat.app.domain.card.CardParser.extract(rawContent, allowedTypes)
        val validated = extraction.card
        if (validated == null) {
            // 非法卡片：移除代码块避免原始 JSON 干扰阅读；若解析失败原因仅是不可用类型，也保持降级文本。
            return extraction.cleanText
        }
        val existing = cardDao.countByMessage(messageId)
        if (existing >= CardProtocol.MAX_CARDS_PER_MESSAGE) return extraction.cleanText
        val now = System.currentTimeMillis()
        val entity = MessageCardEntity(
            cardId = UUID.randomUUID().toString(),
            messageId = messageId,
            threadId = msg.threadId,
            ownerFriendId = ownerFriendId,
            type = validated.type,
            schemaVersion = validated.schemaVersion,
            payloadJson = validated.payloadJson,
            state = CardStates.PENDING,
            createdAt = now,
            updatedAt = now,
        )
        cardDao.upsert(entity)
        return extraction.cleanText
    }

    /**
     * 提交选择题答案：
     * - 卡片必须为 quiz_choice、来源消息活跃且完成、所属好友已启用 study.quiz；
     * - 同一 actionId 重复提交返回 AlreadyHandled，不重复写入结果；
     * - 结果记录用户选择、是否正确、正确答案与时间，仅供本地使用。
     */
    suspend fun submitQuizChoice(
        cardId: String,
        selectedIndex: Int,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val entity = cardDao.findById(cardId) ?: return@run CardActionResult.Invalid("卡片不存在")
        if (entity.type != CardProtocol.TYPE_QUIZ_CHOICE) return@run CardActionResult.Invalid("不支持的卡片动作")
        val receipt = receiptDao.findById(actionId)
        if (receipt != null) return@run CardActionResult.AlreadyHandled(entity.toDomain())
        // 已处理过的卡片无论传入什么 actionId 都不再重复执行（双击/重建/恢复后再次触发）。
        if (entity.state != CardStates.PENDING) return@run CardActionResult.AlreadyHandled(entity.toDomain())
        val message = messageDao.findById(entity.messageId)
        val enabled = entity.ownerFriendId?.let { capabilityRepository.enabledFor(it) } ?: RoleCapabilityPolicy.legacyEnabled()
        val gate = RoleCapabilityPolicy.cardGate(entity.toDomain(), message?.toDomain(), enabled)
        if (gate is com.aichat.app.domain.role.CardGate.ReadOnly) return@run CardActionResult.ReadOnly(gate.reason)
        val payload = CardCodec.decodeQuizPayload(entity.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        if (selectedIndex !in payload.options.indices) return@run CardActionResult.Invalid("选项无效")
        val now = System.currentTimeMillis()
        val result = QuizGrader.grade(payload, selectedIndex, now)
        val resultJson = CardCodec.encodeQuizResult(result)
        val updated = cardDao.settleIfPending(entity.cardId, CardStates.ANSWERED, resultJson, now)
        if (updated == 0) return@run CardActionResult.AlreadyHandled(cardDao.findById(cardId)?.toDomain() ?: entity.toDomain())
        receiptDao.upsert(
            CardActionReceiptEntity(
                actionId = actionId,
                cardId = cardId,
                actionType = ACTION_QUIZ_SUBMIT,
                status = "DONE",
                businessRef = null,
                createdAt = now,
            )
        )
        CardActionResult.Success(cardDao.findById(cardId)?.toDomain() ?: entity.toDomain())
    }

    suspend fun readQuizResult(card: MessageCard): QuizResult? = CardCodec.decodeQuizResult(card.resultJson)

    suspend fun deleteByMessage(messageId: String) = tx.run {
        receiptDao.deleteByMessage(messageId)
        cardDao.deleteByMessage(messageId)
    }

    suspend fun deleteByThread(threadId: String) = tx.run {
        receiptDao.deleteByThread(threadId)
        cardDao.deleteByThread(threadId)
    }

    private fun MessageCardEntity.toDomain() = MessageCard(
        cardId = cardId,
        messageId = messageId,
        threadId = threadId,
        ownerFriendId = ownerFriendId,
        type = type,
        schemaVersion = schemaVersion,
        payloadJson = payloadJson,
        state = state,
        resultJson = resultJson,
        businessRef = businessRef,
        sourceActionId = sourceActionId,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun com.aichat.app.data.local.MessageEntity.toDomain() = com.aichat.app.domain.model.Message(
        id = id,
        threadId = threadId,
        senderType = MessageSender.fromName(senderType),
        senderFriendId = senderFriendId,
        contentType = contentType,
        content = content,
        status = MessageStatus.fromName(status),
        createdAt = createdAt,
        updatedAt = updatedAt,
        replyGroupId = replyGroupId,
        variantIndex = variantIndex,
        activeVersion = activeVersion,
        quoteMessageId = quoteMessageId,
    )

    companion object {
        const val ACTION_QUIZ_SUBMIT = "quiz.submit"
    }
}
