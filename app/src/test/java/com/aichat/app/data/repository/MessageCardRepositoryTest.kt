package com.aichat.app.data.repository

import com.aichat.app.data.local.CardActionReceiptDao
import com.aichat.app.data.local.CardActionReceiptEntity
import com.aichat.app.data.local.DirectTransactionRunner
import com.aichat.app.data.local.FriendCapabilityDao
import com.aichat.app.data.local.FriendCapabilityEntity
import com.aichat.app.data.local.MessageCardDao
import com.aichat.app.data.local.MessageCardEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.data.local.MessageSearchRow
import com.aichat.app.domain.card.CardActionResult
import com.aichat.app.domain.card.CardCodec
import com.aichat.app.domain.card.CardProtocol
import com.aichat.app.domain.card.CardStates
import com.aichat.app.domain.card.QuizChoicePayload
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageCardRepositoryTest {

    private class FakeCapabilityDao : FriendCapabilityDao {
        val items = LinkedHashMap<String, FriendCapabilityEntity>()
        override fun observeByFriend(friendId: String): Flow<List<FriendCapabilityEntity>> =
            flowOf(items.values.filter { it.friendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.friendId == friendId }
        override suspend fun listAll() = items.values.toList()
        override suspend fun find(friendId: String, capabilityId: String) = items["$friendId/$capabilityId"]
        override suspend fun upsert(entity: FriendCapabilityEntity) { items["${entity.friendId}/${entity.capabilityId}"] = entity }
        override suspend fun upsertAll(items: List<FriendCapabilityEntity>) { items.forEach { upsert(it) } }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private class FakeCardDao : MessageCardDao {
        val items = LinkedHashMap<String, MessageCardEntity>()
        override fun observeByThread(threadId: String): Flow<List<MessageCardEntity>> = flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listByThread(threadId: String) = items.values.filter { it.threadId == threadId }
        override suspend fun listByMessage(messageId: String) = items.values.filter { it.messageId == messageId }
        override suspend fun listByMessages(messageIds: List<String>) = items.values.filter { it.messageId in messageIds }
        override suspend fun findById(cardId: String) = items[cardId]
        override suspend fun listAll() = items.values.toList()
        override suspend fun countByMessage(messageId: String) = items.values.count { it.messageId == messageId }
        override suspend fun upsert(entity: MessageCardEntity) { items[entity.cardId] = entity }
        override suspend fun upsertAll(items: List<MessageCardEntity>) { items.forEach { upsert(it) } }
        override suspend fun settleIfPending(cardId: String, state: String, resultJson: String, updatedAt: Long): Int {
            val existing = items[cardId] ?: return 0
            if (existing.state != CardStates.PENDING) return 0
            items[cardId] = existing.copy(state = state, resultJson = resultJson, updatedAt = updatedAt)
            return 1
        }
        override suspend fun deleteByMessage(messageId: String) { items.values.removeAll { it.messageId == messageId } }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private class FakeReceiptDao : CardActionReceiptDao {
        val items = LinkedHashMap<String, CardActionReceiptEntity>()
        override suspend fun findById(actionId: String) = items[actionId]
        override suspend fun listByCard(cardId: String) = items.values.filter { it.cardId == cardId }
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: CardActionReceiptEntity) { items[entity.actionId] = entity }
        override suspend fun deleteByMessage(messageId: String) {}
        override suspend fun deleteByThread(threadId: String) {}
        override suspend fun deleteByCard(cardId: String) { items.values.removeAll { it.cardId == cardId } }
        override suspend fun deleteOrphans() {}
    }

    private class FakeMessageDao : MessageDao {
        val items = LinkedHashMap<String, MessageEntity>()
        override fun observeByThread(threadId: String): Flow<List<MessageEntity>> = flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listAll() = items.values.toList()
        override suspend fun listByThread(threadId: String) = items.values.filter { it.threadId == threadId }
        override suspend fun listPageBefore(threadId: String, beforeRowid: Long?, limit: Int) = emptyList<MessageEntity>()
        override suspend fun listRecentByThread(threadId: String, limit: Int) = emptyList<MessageEntity>()
        override suspend fun findById(id: String) = items[id]
        override suspend fun existsInThread(id: String, threadId: String) = if (items[id]?.threadId == threadId) 1 else 0
        override suspend fun rowIdOf(id: String): Long? = null
        override suspend fun listGroup(groupId: String) = emptyList<MessageEntity>()
        override suspend fun listGroupBySender(groupId: String, senderType: String) = emptyList<MessageEntity>()
        override suspend fun listGroupBySenderAndFriend(groupId: String, senderType: String, senderFriendId: String?) = emptyList<MessageEntity>()
        override suspend fun setActiveVariant(groupId: String, activeId: String) {}
        override suspend fun setVariantIndex(id: String, index: Int) {}
        override suspend fun isInCompressedRange(threadId: String, messageId: String, cursorId: String?) = 0
        override suspend fun lastByThread(threadId: String): MessageEntity? = null
        override suspend fun lastSettledByThread(threadId: String): MessageEntity? = null
        override suspend fun listAfterCursor(threadId: String, cursorId: String?) = emptyList<MessageEntity>()
        override suspend fun listUncompressedComplete(threadId: String, cursorId: String?) = emptyList<MessageEntity>()
        override suspend fun listCompleteByThread(threadId: String) = emptyList<MessageEntity>()
        override suspend fun uncompressedCharCount(threadId: String, cursorId: String?) = 0
        override suspend fun settleIfStreaming(
            id: String, requestId: String?, content: String, reasoning: String?, status: String,
            errorMessage: String?, promptTokens: Int?, completionTokens: Int?, updatedAt: Long,
        ) = 0
        override suspend fun markStreamingInterrupted(now: Long) = 0
        override suspend fun updateStreamingCheckpoint(id: String, content: String, reasoning: String?, updatedAt: Long) = 0
        override suspend fun updateContent(id: String, content: String, updatedAt: Long): Int {
            val existing = items[id] ?: return 0
            items[id] = existing.copy(content = content, updatedAt = updatedAt)
            return 1
        }
        override suspend fun listStreaming(threadId: String) = emptyList<MessageEntity>()
        override suspend fun search(query: String, escaped: String, threadId: String?, fromTime: Long?, toTime: Long?, limit: Int, offset: Int) = emptyList<MessageSearchRow>()
        override suspend fun searchCount(escaped: String, threadId: String?, fromTime: Long?, toTime: Long?) = 0
        override suspend fun upsert(entity: MessageEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private val capabilityDao = FakeCapabilityDao()
    private val cardDao = FakeCardDao()
    private val receiptDao = FakeReceiptDao()
    private val messageDao = FakeMessageDao()
    private val capabilityRepository = RoleCapabilityRepository(capabilityDao)
    private val repository = MessageCardRepository(cardDao, receiptDao, messageDao, capabilityRepository, DirectTransactionRunner)

    private val quizFence = """
        ```aichat-card
        {"schemaVersion":1,"type":"quiz_choice","payload":{"question":"1+1=?","options":["1","2","3"],"correctIndex":1,"explanation":"等于二","topic":"算术"}}
        ```
    """.trimIndent()

    private fun seedMessage(id: String = "m1", active: Boolean = true, status: String = "COMPLETE"): MessageEntity {
        val m = MessageEntity(
            id = id, threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
            content = "题目正文", status = status, createdAt = 1, updatedAt = 1,
            replyGroupId = "g1", variantIndex = 0, activeVersion = active,
        )
        messageDao.items[id] = m
        return m
    }

    private suspend fun enable(friendId: String, vararg ids: String) {
        capabilityRepository.save(friendId, RoleCapabilityPolicy.effective(setOf(CapabilityIds.CORE_CHAT) + ids))
    }

    @Test
    fun `ingest extracts card and returns cleaned content when quiz enabled`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        val cleaned = repository.ingestFromAssistantMessage("m1", "题目正文\n$quizFence", "f1")
        assertEquals("题目正文", cleaned)
        val cards = cardDao.listByMessage("m1")
        assertEquals(1, cards.size)
        val card = cards.first()
        assertEquals(CardProtocol.TYPE_QUIZ_CHOICE, card.type)
        assertEquals(CardStates.PENDING, card.state)
        assertEquals("f1", card.ownerFriendId)
        val payload = CardCodec.decodeQuizPayload(card.payloadJson)!!
        assertEquals(1, payload.correctIndex)
        assertEquals(listOf("1", "2", "3"), payload.options)
    }

    @Test
    fun `ingest rejects card when capability disabled and no card is stored`() = runTest {
        enable("f1") // 仅聊天 + 记忆，未启用 study.quiz
        seedMessage()
        val cleaned = repository.ingestFromAssistantMessage("m1", "题目正文\n$quizFence", "f1")
        assertEquals("题目正文", cleaned)
        assertTrue(cardDao.listByMessage("m1").isEmpty())
    }

    @Test
    fun `ingest rejects malformed card but strips block`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        val raw = "正文\n```aichat-card\n{broken\n```"
        val cleaned = repository.ingestFromAssistantMessage("m1", raw, "f1")
        assertEquals("正文", cleaned)
        assertTrue(cardDao.listByMessage("m1").isEmpty())
    }

    @Test
    fun `submit quiz grades locally and marks card answered`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        val result = repository.submitQuizChoice(card.cardId, 1)
        assertTrue(result is CardActionResult.Success)
        val updated = cardDao.findById(card.cardId)!!
        assertEquals(CardStates.ANSWERED, updated.state)
        val graded = CardCodec.decodeQuizResult(updated.resultJson)!!
        assertTrue(graded.correct)
        assertEquals(1, graded.selectedIndex)
        assertEquals(1, receiptDao.listAll().size)
    }

    @Test
    fun `duplicate action with same actionId is idempotent`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        val first = repository.submitQuizChoice(card.cardId, 0, actionId = "a1")
        assertTrue(first is CardActionResult.Success)
        val again = repository.submitQuizChoice(card.cardId, 1, actionId = "a1")
        assertTrue(again is CardActionResult.AlreadyHandled)
        // 第一次判错，第二次未被覆盖。
        assertFalse(CardCodec.decodeQuizResult(cardDao.findById(card.cardId)!!.resultJson)!!.correct)
        assertEquals(1, receiptDao.listAll().size)
    }

    @Test
    fun `second submit with new action on answered card is AlreadyHandled`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        assertTrue(repository.submitQuizChoice(card.cardId, 1, actionId = "a1") is CardActionResult.Success)
        assertTrue(repository.submitQuizChoice(card.cardId, 1, actionId = "a2") is CardActionResult.AlreadyHandled)
    }

    @Test
    fun `invalid option index is rejected`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        val result = repository.submitQuizChoice(card.cardId, 9)
        assertTrue(result is CardActionResult.Invalid)
        assertEquals(CardStates.PENDING, cardDao.findById(card.cardId)!!.state)
    }

    @Test
    fun `old inactive message version card is read only`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage(active = false)
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        val result = repository.submitQuizChoice(card.cardId, 1)
        assertTrue(result is CardActionResult.ReadOnly)
        assertEquals(CardStates.PENDING, cardDao.findById(card.cardId)!!.state)
    }

    @Test
    fun `card cannot be submitted after capability disabled`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        // 关闭能力：卡片保留但不可再操作。
        enable("f1")
        val result = repository.submitQuizChoice(card.cardId, 1)
        assertTrue(result is CardActionResult.ReadOnly)
        assertEquals(1, cardDao.listByMessage("m1").size)
        assertTrue(receiptDao.listAll().isEmpty())
    }

    @Test
    fun `source message missing makes card read only`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage()
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        messageDao.delete("m1")
        val result = repository.submitQuizChoice(card.cardId, 1)
        assertTrue(result is CardActionResult.ReadOnly)
    }

    @Test
    fun `incomplete message card is read only`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage(status = "STREAMING")
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        val card = cardDao.listByMessage("m1").first()
        assertTrue(repository.submitQuizChoice(card.cardId, 1) is CardActionResult.ReadOnly)
    }

    @Test
    fun `missing card returns invalid`() = runTest {
        assertTrue(repository.submitQuizChoice("nope", 1) is CardActionResult.Invalid)
    }

    @Test
    fun `cardsForMessages groups by message id`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage("m1")
        seedMessage("m2")
        repository.ingestFromAssistantMessage("m1", quizFence, "f1")
        repository.ingestFromAssistantMessage("m2", quizFence, "f1")
        val map = repository.cardsForMessages(listOf("m1", "m2"))
        assertEquals(1, map["m1"]?.size)
        assertEquals(1, map["m2"]?.size)
        assertNotNull(map["m2"]!!.first())
        assertEquals(emptyMap<String, List<com.aichat.app.domain.card.MessageCard>>(), repository.cardsForMessages(emptyList()))
    }
}
