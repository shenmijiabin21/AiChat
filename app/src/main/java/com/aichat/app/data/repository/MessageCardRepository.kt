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
import com.aichat.app.domain.card.EventNoteResult
import com.aichat.app.domain.card.MessageCard
import com.aichat.app.domain.card.MoodCheckinResult
import com.aichat.app.domain.card.QuizGrader
import com.aichat.app.domain.card.QuizResult
import com.aichat.app.domain.card.ReminderProposalResult
import com.aichat.app.domain.card.TodoProposalResult
import com.aichat.app.domain.model.MessageSender
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.role.CardGate
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 互动卡片持久化与动作分发（P3-02 基础 + P4 角色卡片）：
 * - 卡片只在消息完成（COMPLETE）后写入，随 messageId 与消息版本绑定；
 * - 有副作用的动作（提交答案、确认心情/事件/待办/提醒）带唯一 actionId，
 *   事务内落回执 + 原子状态迁移，并写入对应业务数据；重复点击/重建/重试不重复生效；
 * - 旧版本消息、已关闭能力、已处理卡片均只读；备份恢复不会自动重放任何动作；
 * - 业务数据默认归属卡片所属好友（ownerFriendId），不跨角色共享。
 */
@Singleton
class MessageCardRepository @Inject constructor(
    private val cardDao: MessageCardDao,
    private val receiptDao: CardActionReceiptDao,
    private val messageDao: MessageDao,
    private val capabilityRepository: RoleCapabilityRepository,
    private val tx: TransactionRunner,
    private val companionRepository: CompanionRepository? = null,
    private val studyRepository: StudyRepository? = null,
    private val lifeRepository: LifeRepository? = null,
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
     * 返回清理后的正文（卡片代码块已移除）；非法/未启用等情况返回清理后文本（降级为普通文本）。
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
            // 非法/未启用卡片：移除代码块避免原始 JSON 干扰阅读。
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

    // ---- 公共门控与幂等工具 ----

    /**
     * 打开一张卡片动作的前置校验：卡片存在、类型匹配、未处理、能力开启、来源消息活跃且完成。
     * 返回 (entity, enabled) 或直接返回失败结果。
     */
    private suspend fun prepareAction(
        cardId: String,
        actionId: String,
        expectedType: String,
    ): Pair<MessageCardEntity?, CardActionResult?> {
        val entity = cardDao.findById(cardId) ?: return null to CardActionResult.Invalid("卡片不存在")
        if (entity.type != expectedType) return null to CardActionResult.Invalid("不支持的卡片动作")
        if (receiptDao.findById(actionId) != null) return null to CardActionResult.AlreadyHandled(entity.toDomain())
        // 已处理过的卡片无论传入什么 actionId 都不再重复执行。
        if (entity.state != CardStates.PENDING) return null to CardActionResult.AlreadyHandled(entity.toDomain())
        val message = messageDao.findById(entity.messageId)
        val enabled = entity.ownerFriendId?.let { capabilityRepository.enabledFor(it) } ?: RoleCapabilityPolicy.legacyEnabled()
        val gate = RoleCapabilityPolicy.cardGate(entity.toDomain(), message?.toDomain(), enabled)
        if (gate is CardGate.ReadOnly) return null to CardActionResult.ReadOnly(gate.reason)
        return entity to null
    }

    private suspend fun finishAction(
        entity: MessageCardEntity,
        actionId: String,
        actionType: String,
        state: String,
        resultJson: String,
        businessRef: String?,
        now: Long,
    ): CardActionResult {
        val updated = cardDao.settleIfPending(entity.cardId, state, resultJson, now)
        if (updated == 0) {
            return CardActionResult.AlreadyHandled(cardDao.findById(entity.cardId)?.toDomain() ?: entity.toDomain())
        }
        if (businessRef != null && entity.businessRef != businessRef) {
            cardDao.upsert(
                cardDao.findById(entity.cardId)!!.copy(businessRef = businessRef)
            )
        }
        receiptDao.upsert(
            CardActionReceiptEntity(
                actionId = actionId,
                cardId = entity.cardId,
                actionType = actionType,
                status = "DONE",
                businessRef = businessRef,
                createdAt = now,
            )
        )
        return CardActionResult.Success(cardDao.findById(entity.cardId)?.toDomain() ?: entity.toDomain())
    }

    // ---- 学习：选择题 ----

    /**
     * 提交单选题答案：本地判分、持久化卡片结果并记录一次学习尝试。
     * 重复点击/重建后再次提交由 actionId 与状态原子迁移保护。
     */
    suspend fun submitQuizChoice(
        cardId: String,
        selectedIndex: Int,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_QUIZ_CHOICE)
        if (early != null) return@run early
        val payload = CardCodec.decodeQuizPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        if (selectedIndex !in payload.options.indices) return@run CardActionResult.Invalid("选项无效")
        val now = System.currentTimeMillis()
        val result = QuizGrader.grade(payload, selectedIndex, now)
        val attemptId = studyRepository?.recordAttempt(
            friendId = entity.ownerFriendId.orEmpty(),
            topicTitle = payload.topic,
            questionType = "SINGLE",
            question = payload.question,
            userAnswer = payload.options[selectedIndex],
            correct = result.correct,
            correctAnswer = payload.options[payload.correctIndex],
            explanation = payload.explanation,
            evaluationSource = "LOCAL",
            sourceMessageId = entity.messageId,
            now = now,
        )?.id
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_QUIZ_SUBMIT,
            state = CardStates.ANSWERED,
            resultJson = CardCodec.encodeQuizResult(result),
            businessRef = attemptId,
            now = now,
        )
    }

    /** 提交多选题答案：完全匹配答案集合才算正确。 */
    suspend fun submitQuizMultiChoice(
        cardId: String,
        selectedIndices: Collection<Int>,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_QUIZ_MULTI_CHOICE)
        if (early != null) return@run early
        val payload = CardCodec.decodeQuizMultiPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        if (selectedIndices.isEmpty() || selectedIndices.any { it !in payload.options.indices }) {
            return@run CardActionResult.Invalid("选项无效")
        }
        val now = System.currentTimeMillis()
        val result = QuizGrader.gradeMulti(payload, selectedIndices, now)
        val userText = result.selectedIndices.joinToString("、") { "${('A' + it)}.${payload.options[it]}" }
        val correctText = result.correctIndices.joinToString("、") { "${('A' + it)}.${payload.options[it]}" }
        val attemptId = studyRepository?.recordAttempt(
            friendId = entity.ownerFriendId.orEmpty(),
            topicTitle = payload.topic,
            questionType = "MULTI",
            question = payload.question,
            userAnswer = userText,
            correct = result.correct,
            correctAnswer = correctText,
            explanation = payload.explanation,
            evaluationSource = "LOCAL",
            sourceMessageId = entity.messageId,
            now = now,
        )?.id
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_QUIZ_MULTI_SUBMIT,
            state = CardStates.ANSWERED,
            resultJson = CardCodec.encodeQuizMultiResult(result),
            businessRef = attemptId,
            now = now,
        )
    }

    /** 提交简答题作答：记录作答与尝试（尚未判定），随后可由用户触发 AI 评估或手动修正。 */
    suspend fun submitShortAnswer(
        cardId: String,
        answer: String,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_QUIZ_SHORT_ANSWER)
        if (early != null) return@run early
        val clean = answer.trim()
        if (clean.isEmpty()) return@run CardActionResult.Invalid("请先作答")
        if (clean.length > CardProtocol.MAX_SHORT_ANSWER_CHARS) return@run CardActionResult.Invalid("作答过长")
        val payload = CardCodec.decodeQuizShortPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        val now = System.currentTimeMillis()
        val result = QuizGrader.gradeShort(clean, now, source = "LOCAL", evaluatedCorrect = null)
        val attemptId = studyRepository?.recordAttempt(
            friendId = entity.ownerFriendId.orEmpty(),
            topicTitle = payload.topic,
            questionType = "SHORT",
            question = payload.question,
            userAnswer = clean,
            correct = null,
            correctAnswer = payload.referenceAnswer,
            explanation = payload.explanation,
            evaluationSource = "LOCAL",
            sourceMessageId = entity.messageId,
            now = now,
        )?.id
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_SHORT_SUBMIT,
            state = CardStates.ANSWERED,
            resultJson = CardCodec.encodeQuizShortResult(result),
            businessRef = attemptId,
            now = now,
        )
    }

    /**
     * 简答题评估结果（用户选择 AI 辅助判断或手动修正后调用）：
     * 只更新结果与对应学习尝试，明确标注来源（AI 评估可能有误，不走本地客观判分）。
     * 不改变卡片终态，也不创建新的答题尝试。
     */
    suspend fun updateShortAnswerEvaluation(
        cardId: String,
        correct: Boolean?,
        source: String,
        answer: String? = null,
        explanation: String? = null,
        now: Long = System.currentTimeMillis(),
    ): CardActionResult = tx.run {
        val entity = cardDao.findById(cardId) ?: return@run CardActionResult.Invalid("卡片不存在")
        if (entity.type != CardProtocol.TYPE_QUIZ_SHORT_ANSWER) return@run CardActionResult.Invalid("不支持的卡片动作")
        // 重新评估仍要求来源消息活跃/完成且能力开启（关闭能力后卡片只读）。
        val message = messageDao.findById(entity.messageId)?.toDomain()
        val enabled = entity.ownerFriendId?.let { capabilityRepository.enabledFor(it) } ?: RoleCapabilityPolicy.legacyEnabled()
        val activeGate = RoleCapabilityPolicy.cardGate(entity.toDomain(), message, enabled)
        if (message == null) return@run CardActionResult.ReadOnly("卡片来源消息已删除")
        if (!message.activeVersion) return@run CardActionResult.ReadOnly("旧版本消息的卡片不可操作")
        if (message.status != MessageStatus.COMPLETE) return@run CardActionResult.ReadOnly("消息未完成，卡片不可操作")
        if (!RoleCapabilityPolicy.canUse(enabled, com.aichat.app.domain.role.CapabilityIds.STUDY_QUIZ)) {
            return@run CardActionResult.ReadOnly("已关闭「随堂练习」，卡片仅可查看")
        }
        if (activeGate is CardGate.ReadOnly && entity.state != CardStates.PENDING && !activeGate.reason.contains("卡片已处理")) {
            return@run CardActionResult.ReadOnly(activeGate.reason)
        }
        val existing = CardCodec.decodeQuizShortResult(entity.resultJson)
            ?: return@run CardActionResult.Invalid("简答题尚未提交")
        val newAnswer = answer?.trim()?.takeIf { it.isNotEmpty() } ?: existing.answer
        val updated = existing.copy(
            answer = newAnswer,
            evaluatedCorrect = correct,
            evaluationSource = source,
            answeredAt = now,
        )
        cardDao.upsert(entity.copy(resultJson = CardCodec.encodeQuizShortResult(updated), updatedAt = now))
        val attemptId = entity.businessRef
        if (attemptId != null) {
            studyRepository?.evaluateAttempt(attemptId, correct, newAnswer, source, explanation)
        }
        CardActionResult.Success((cardDao.findById(cardId) ?: entity).toDomain())
    }

    suspend fun readQuizResult(card: MessageCard): QuizResult? = CardCodec.decodeQuizResult(card.resultJson)

    // ---- 陪伴：心情打卡 / 重要事件 ----

    /** 确认心情打卡：由 CardActionDispatcher/卡片仓库写入用户选择的心情日记。 */
    suspend fun confirmMoodCheckin(
        cardId: String,
        mood: String,
        note: String? = null,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_MOOD_CHECKIN)
        if (early != null) return@run early
        val payload = CardCodec.decodeMoodPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        val cleanMood = mood.trim()
        if (cleanMood.isEmpty() || cleanMood.length > CardProtocol.MAX_MOOD_LABEL_CHARS) {
            return@run CardActionResult.Invalid("请选择心情")
        }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanNote != null && cleanNote.length > CardProtocol.MAX_MOOD_NOTE_CHARS) {
            return@run CardActionResult.Invalid("备注过长")
        }
        val repo = companionRepository ?: return@run CardActionResult.Invalid("心情记录不可用")
        val now = System.currentTimeMillis()
        val owner = entity.ownerFriendId.orEmpty()
        val saved = repo.recordMood(owner, cleanMood, cleanNote, now = now, sourceMessageId = entity.messageId)
        val result = MoodCheckinResult(mood = cleanMood, note = cleanNote, recordedAt = now)
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_MOOD_CONFIRM,
            state = CardStates.ACCEPTED,
            resultJson = CardCodec.encodeMoodResult(result),
            businessRef = saved.id,
            now = now,
        )
    }

    /** 确认重要事件：由用户确认后保存；默认不共享给上下文。 */
    suspend fun confirmEventNote(
        cardId: String,
        title: String,
        detail: String,
        shareable: Boolean,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_EVENT_NOTE)
        if (early != null) return@run early
        val payload = CardCodec.decodeEventPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        val cleanTitle = title.trim().take(CardProtocol.MAX_EVENT_TITLE_CHARS)
        if (cleanTitle.isEmpty()) return@run CardActionResult.Invalid("请填写事件标题")
        val cleanDetail = detail.trim().take(CardProtocol.MAX_EVENT_DETAIL_CHARS)
        val repo = companionRepository ?: return@run CardActionResult.Invalid("事件记录不可用")
        val now = System.currentTimeMillis()
        val saved = repo.saveEvent(entity.ownerFriendId.orEmpty(), cleanTitle, cleanDetail, shareable, now, entity.messageId, occurredAt = payload.occurredAt)
        val result = EventNoteResult(eventId = saved.id, savedAt = now, accepted = true)
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_EVENT_CONFIRM,
            state = CardStates.ACCEPTED,
            resultJson = CardCodec.encodeEventResult(result),
            businessRef = saved.id,
            now = now,
        )
    }

    // ---- 生活：待办建议 / 提醒建议 ----

    /** 确认待办建议：标题/备注/截止时间/优先级由用户确认后创建本地待办。 */
    suspend fun confirmTodoProposal(
        cardId: String,
        title: String,
        notes: String,
        dueAt: Long?,
        priority: Int,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_TODO_PROPOSAL)
        if (early != null) return@run early
        val payload = CardCodec.decodeTodoProposalPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        val cleanTitle = title.trim().take(CardProtocol.MAX_TODO_TITLE_CHARS)
        if (cleanTitle.isEmpty()) return@run CardActionResult.Invalid("请填写待办标题")
        val repo = lifeRepository ?: return@run CardActionResult.Invalid("待办不可用")
        val now = System.currentTimeMillis()
        val saved = repo.createTodo(
            friendId = entity.ownerFriendId.orEmpty(),
            title = cleanTitle,
            notes = notes.trim().take(CardProtocol.MAX_TODO_DETAIL_CHARS),
            dueAt = dueAt?.takeIf { it > 0 },
            priority = priority.coerceIn(1, CardProtocol.MAX_TODO_PRIORITY),
            sourceMessageId = entity.messageId,
            now = now,
        )
        val result = TodoProposalResult(todoId = saved.id, accepted = true, handledAt = now)
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_TODO_CONFIRM,
            state = CardStates.ACCEPTED,
            resultJson = CardCodec.encodeTodoProposalResult(result),
            businessRef = saved.id,
            now = now,
        )
    }

    /**
     * 确认提醒建议：提醒时间必须由用户确认且晚于现在；时间不确定返回 Invalid 提示用户填写。
     * 创建的提醒归属卡片所属好友，并本地排程（不触发模型请求）。
     */
    suspend fun confirmReminderProposal(
        cardId: String,
        title: String,
        remindAt: Long?,
        note: String,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val (entity, early) = prepareAction(cardId, actionId, CardProtocol.TYPE_REMINDER_PROPOSAL)
        if (early != null) return@run early
        val payload = CardCodec.decodeReminderProposalPayload(entity!!.payloadJson)
            ?: return@run CardActionResult.Invalid("卡片内容损坏")
        val cleanTitle = title.trim().take(CardProtocol.MAX_REMINDER_TITLE_CHARS)
        if (cleanTitle.isEmpty()) return@run CardActionResult.Invalid("请填写提醒内容")
        val repo = lifeRepository ?: return@run CardActionResult.Invalid("提醒不可用")
        val now = System.currentTimeMillis()
        val validAt = remindAt?.takeIf { it > now } ?: return@run CardActionResult.Invalid("请先确认一个晚于现在的提醒时间")
        val saved = repo.createReminder(
            friendId = entity.ownerFriendId.orEmpty(),
            title = cleanTitle,
            remindAt = validAt,
            note = note.trim().take(CardProtocol.MAX_REMINDER_NOTE_CHARS),
            sourceMessageId = entity.messageId,
            now = now,
        )
        val result = ReminderProposalResult(reminderId = saved.id, accepted = true, handledAt = now)
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_REMINDER_CONFIRM,
            state = CardStates.ACCEPTED,
            resultJson = CardCodec.encodeReminderProposalResult(result),
            businessRef = saved.id,
            now = now,
        )
    }

    /** 忽略提案类卡片（不写业务数据），支持待办/提醒/事件建议。 */
    suspend fun dismissProposal(
        cardId: String,
        actionId: String = UUID.randomUUID().toString(),
    ): CardActionResult = tx.run {
        val entity = cardDao.findById(cardId) ?: return@run CardActionResult.Invalid("卡片不存在")
        val dismissibleTypes = setOf(
            CardProtocol.TYPE_TODO_PROPOSAL,
            CardProtocol.TYPE_REMINDER_PROPOSAL,
            CardProtocol.TYPE_EVENT_NOTE,
        )
        if (entity.type !in dismissibleTypes) return@run CardActionResult.Invalid("该卡片不支持忽略")
        if (receiptDao.findById(actionId) != null) return@run CardActionResult.AlreadyHandled(entity.toDomain())
        if (entity.state != CardStates.PENDING) return@run CardActionResult.AlreadyHandled(entity.toDomain())
        val message = messageDao.findById(entity.messageId)
        val enabled = entity.ownerFriendId?.let { capabilityRepository.enabledFor(it) } ?: RoleCapabilityPolicy.legacyEnabled()
        val gate = RoleCapabilityPolicy.cardGate(entity.toDomain(), message?.toDomain(), enabled)
        if (gate is CardGate.ReadOnly) return@run CardActionResult.ReadOnly(gate.reason)
        val now = System.currentTimeMillis()
        finishAction(
            entity = entity,
            actionId = actionId,
            actionType = ACTION_DISMISS,
            state = CardStates.DISMISSED,
            resultJson = "",
            businessRef = null,
            now = now,
        )
    }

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
        const val ACTION_QUIZ_MULTI_SUBMIT = "quiz.multi.submit"
        const val ACTION_SHORT_SUBMIT = "quiz.short.submit"
        const val ACTION_MOOD_CONFIRM = "mood.confirm"
        const val ACTION_EVENT_CONFIRM = "event.confirm"
        const val ACTION_TODO_CONFIRM = "todo.confirm"
        const val ACTION_REMINDER_CONFIRM = "reminder.confirm"
        const val ACTION_DISMISS = "card.dismiss"
    }
}
