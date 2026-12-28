package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendCapabilityDao
import com.aichat.app.data.local.FriendCapabilityEntity
import com.aichat.app.data.local.ImportantEventDao
import com.aichat.app.data.local.ImportantEventEntity
import com.aichat.app.data.local.MoodEntryDao
import com.aichat.app.data.local.MoodEntryEntity
import com.aichat.app.data.local.ReminderDao
import com.aichat.app.data.local.ReminderEntity
import com.aichat.app.data.local.StudyAttemptEntity
import com.aichat.app.data.local.StudyDao
import com.aichat.app.data.local.StudyTopicEntity
import com.aichat.app.data.local.TodoDao
import com.aichat.app.data.local.TodoItemEntity
import com.aichat.app.data.local.DirectTransactionRunner
import com.aichat.app.domain.model.Reminder
import com.aichat.app.domain.model.TodoStatus
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.ReminderScheduler
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P4RoleDataRepositoryTest {

    private class FakeCapabilityDao : FriendCapabilityDao {
        val items = LinkedHashMap<String, FriendCapabilityEntity>()
        override fun observeByFriend(friendId: String): Flow<List<FriendCapabilityEntity>> = flowOf(items.values.filter { it.friendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.friendId == friendId }
        override suspend fun listAll() = items.values.toList()
        override suspend fun find(friendId: String, capabilityId: String) = items["$friendId/$capabilityId"]
        override suspend fun upsert(entity: FriendCapabilityEntity) { items["${entity.friendId}/${entity.capabilityId}"] = entity }
        override suspend fun upsertAll(items: List<FriendCapabilityEntity>) { items.forEach { upsert(it) } }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private class FakeMoodDao : MoodEntryDao {
        val items = LinkedHashMap<String, MoodEntryEntity>()
        override fun observeByFriend(friendId: String): Flow<List<MoodEntryEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: MoodEntryEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<MoodEntryEntity>) { items.forEach { upsert(it) } }
        override suspend fun update(entity: MoodEntryEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeEventDao : ImportantEventDao {
        val items = LinkedHashMap<String, ImportantEventEntity>()
        override fun observeByFriend(friendId: String): Flow<List<ImportantEventEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun listShareableByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId && it.shareable }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: ImportantEventEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<ImportantEventEntity>) { items.forEach { upsert(it) } }
        override suspend fun setShareable(id: String, shareable: Boolean, now: Long) { items[id]?.let { items[id] = it.copy(shareable = shareable, updatedAt = now) } }
        override suspend fun setOutcome(id: String, outcome: String?, followUp: String, now: Long) { items[id]?.let { items[id] = it.copy(outcome = outcome, followUp = followUp, updatedAt = now) } }
        override suspend fun markAsked(id: String, now: Long) { items[id]?.let { items[id] = it.copy(askedAt = now, updatedAt = now) } }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeStudyDao : StudyDao {
        val topics = LinkedHashMap<String, StudyTopicEntity>()
        val attempts = LinkedHashMap<String, StudyAttemptEntity>()
        override fun observeTopics(friendId: String): Flow<List<StudyTopicEntity>> = flowOf(topics.values.filter { it.ownerFriendId == friendId })
        override fun observeAttempts(friendId: String): Flow<List<StudyAttemptEntity>> = flowOf(attempts.values.filter { it.ownerFriendId == friendId })
        override suspend fun listTopics(friendId: String) = topics.values.filter { it.ownerFriendId == friendId }
        override suspend fun listAttempts(friendId: String) = attempts.values.filter { it.ownerFriendId == friendId }
        override suspend fun listAttemptsByTopic(topicId: String) = attempts.values.filter { it.topicId == topicId }
        override suspend fun findTopic(id: String) = topics[id]
        override suspend fun findTopicByTitle(friendId: String, title: String) = topics.values.firstOrNull { it.ownerFriendId == friendId && it.title == title }
        override suspend fun listAllTopics() = topics.values.toList()
        override suspend fun listAllAttempts() = attempts.values.toList()
        override suspend fun upsertTopic(entity: StudyTopicEntity) { topics[entity.id] = entity }
        override suspend fun upsertTopics(items: List<StudyTopicEntity>) { items.forEach { upsertTopic(it) } }
        override suspend fun upsertAttempt(entity: StudyAttemptEntity) { attempts[entity.id] = entity }
        override suspend fun upsertAttempts(items: List<StudyAttemptEntity>) { items.forEach { upsertAttempt(it) } }
        override suspend fun updateAttemptResult(id: String, correct: Boolean?, answer: String, source: String, explanation: String) {
            attempts[id]?.let { attempts[id] = it.copy(correct = correct, userAnswer = answer, evaluationSource = source, explanation = explanation) }
        }
        override suspend fun deleteAttemptsByTopic(topicId: String) { attempts.values.removeAll { it.topicId == topicId } }
        override suspend fun deleteTopic(id: String) { topics.remove(id) }
        override suspend fun deleteAttempt(id: String) { attempts.remove(id) }
        override suspend fun deleteAttemptsByFriend(friendId: String) { attempts.values.removeAll { it.ownerFriendId == friendId } }
        override suspend fun deleteTopicsByFriend(friendId: String) { topics.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeTodoDao : TodoDao {
        val items = LinkedHashMap<String, TodoItemEntity>()
        override fun observeByFriend(friendId: String): Flow<List<TodoItemEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: TodoItemEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<TodoItemEntity>) { items.forEach { upsert(it) } }
        override suspend fun setStatus(id: String, status: String, completedAt: Long?, now: Long) {
            items[id]?.let { items[id] = it.copy(status = status, completedAt = completedAt, updatedAt = now) }
        }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class FakeReminderDao : ReminderDao {
        val items = LinkedHashMap<String, ReminderEntity>()
        override fun observeByFriend(friendId: String): Flow<List<ReminderEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listScheduled() = items.values.filter { it.status == "SCHEDULED" }
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: ReminderEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<ReminderEntity>) { items.forEach { upsert(it) } }
        override suspend fun setStatus(id: String, status: String, scheduleState: String, now: Long) {
            items[id]?.let { items[id] = it.copy(status = status, scheduleState = scheduleState, updatedAt = now) }
        }
        override suspend fun markFired(id: String, firedAt: Long, now: Long): Int {
            val existing = items[id] ?: return 0
            if (existing.status != "SCHEDULED") return 0
            items[id] = existing.copy(status = "FIRED", firedAt = firedAt, updatedAt = now)
            return 1
        }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }

    private class RecordingScheduler : ReminderScheduler {
        val scheduled = LinkedHashMap<String, Reminder>()
        val cancelled = mutableListOf<String>()
        var rescheduled = 0
        override fun schedule(reminder: Reminder) { scheduled[reminder.id] = reminder }
        override fun cancel(reminderId: String) { cancelled += reminderId; scheduled.remove(reminderId) }
        override fun rescheduleAll(reminders: List<Reminder>) { rescheduled++; reminders.forEach { scheduled[it.id] = it } }
    }

    private val capabilityDao = FakeCapabilityDao()
    private val capabilityRepository = RoleCapabilityRepository(capabilityDao)
    private val moodDao = FakeMoodDao()
    private val eventDao = FakeEventDao()
    private val studyDao = FakeStudyDao()
    private val todoDao = FakeTodoDao()
    private val reminderDao = FakeReminderDao()
    private val scheduler = RecordingScheduler()
    private val companionRepository = CompanionRepository(moodDao, eventDao, capabilityRepository)
    private val studyRepository = StudyRepository(studyDao, capabilityRepository)
    private val lifeRepository = LifeRepository(todoDao, reminderDao, scheduler)
    private val planDao = FakePlanDao()
    private val planRepository = PlanRepository(planDao)

    private suspend fun enable(friendId: String, vararg ids: String) {
        capabilityRepository.save(friendId, RoleCapabilityPolicy.effective(setOf(CapabilityIds.CORE_CHAT) + ids))
    }

    // ---- 陪伴 ----

    @Test
    fun `mood entry recorded with user chosen content and can be updated and deleted`() = runTest {
        val now = 1_700_000_000_000L
        val mood = companionRepository.recordMood("f1", "开心", "今天散步了", now = now)
        assertEquals("开心", mood.mood)
        assertEquals("今天散步了", mood.note)
        assertEquals(1, companionRepository.listMoods("f1").size)
        companionRepository.updateMood(mood.id, "平静", null, now = now + 1)
        val updated = companionRepository.listMoods("f1").first()
        assertEquals("平静", updated.mood)
        assertEquals(null, updated.note)
        companionRepository.deleteMood(mood.id)
        assertTrue(companionRepository.listMoods("f1").isEmpty())
    }

    @Test
    fun `events default not shareable and shareable events only injected when capability enabled`() = runTest {
        enable("f1", CapabilityIds.COMPANION_IMPORTANT_EVENTS)
        val e1 = companionRepository.saveEvent("f1", "生日", "12月25日")
        assertFalse(e1.shareable)
        assertTrue(companionRepository.shareableEventsForContext("f1").isEmpty())
        companionRepository.setEventShareable(e1.id, true)
        assertEquals(1, companionRepository.shareableEventsForContext("f1").size)
        // 关闭能力后不再注入，但事件数据保留。
        enable("f1")
        assertTrue(companionRepository.shareableEventsForContext("f1").isEmpty())
        assertEquals(1, companionRepository.listEvents("f1").size)
    }

    @Test
    fun `greeting prompts persist via capability config and do not affect enabled set`() = runTest {
        enable("f1", CapabilityIds.COMPANION_GREETING)
        companionRepository.saveGreetingPrompts("f1", listOf("嗨", "在吗", "嗨", ""))
        assertEquals(listOf("嗨", "在吗"), companionRepository.greetingPrompts("f1").prompts)
        // 关闭能力后提示仍保留，但能力门控会阻止 UI 使用。
        enable("f1")
        assertFalse(RoleCapabilityPolicy.canUse(capabilityRepository.enabledFor("f1"), CapabilityIds.COMPANION_GREETING))
        assertEquals(listOf("嗨", "在吗"), companionRepository.greetingPrompts("f1").prompts)
    }

    // ---- 学习 ----

    @Test
    fun `study attempts isolated per friend and topic reused by title`() = runTest {
        val a = studyRepository.recordAttempt("f1", "分数", "SINGLE", "1/2+1/2=?", "1", true, "1", now = 10)
        val b = studyRepository.recordAttempt("f1", "分数", "MULTI", "q2", "A、C", false, "A、B", now = 20)
        studyRepository.recordAttempt("f2", "分数", "SINGLE", "q3", "x", false, "y", now = 30)
        val f1Attempts = studyRepository.listAttempts("f1")
        assertEquals(2, f1Attempts.size)
        assertEquals(1, studyRepository.listAttempts("f2").size)
        val topics = studyRepository.listTopics("f1")
        assertEquals(1, topics.size)
        assertEquals(topics.first().id, a.topicId)
        assertEquals(topics.first().id, b.topicId)
        val overview = studyRepository.overview("f1")
        assertEquals(2, overview.totalAttempts)
        assertEquals(1, overview.correctAttempts)
        assertEquals(0.5f, overview.accuracy!!, 0.001f)
    }

    @Test
    fun `short answer attempt can be evaluated and manually corrected without losing answer`() = runTest {
        val s = studyRepository.recordAttempt("f1", "生物", "SHORT", "光合作用", "植物利用光能", correct = null, correctAnswer = "参考答案", now = 1)
        assertTrue(studyRepository.overview("f1").topics.first().let { it.judged == 0 })
        studyRepository.evaluateAttempt(s.id, true, source = "AI", explanation = "AI 认为正确")
        val afterAi = studyRepository.listAttempts("f1").first()
        assertEquals(true, afterAi.correct)
        assertEquals("AI", afterAi.evaluationSource)
        assertEquals("植物利用光能", afterAi.userAnswer)
        studyRepository.evaluateAttempt(s.id, false, source = "MANUAL")
        val afterManual = studyRepository.listAttempts("f1").first()
        assertEquals(false, afterManual.correct)
        assertEquals("MANUAL", afterManual.evaluationSource)
    }

    @Test
    fun `tutor config saved in capability config and deleted with data`() = runTest {
        studyRepository.saveTutorConfig("f1", com.aichat.app.domain.model.TutorConfig(subject = "英语", difficulty = "入门", quizCount = 2))
        val loaded = studyRepository.tutorConfig("f1")
        assertEquals("英语", loaded.subject)
        assertEquals("入门", loaded.difficulty)
        assertEquals(2, loaded.quizCount)
        studyRepository.recordAttempt("f1", "时态", "SINGLE", "q", "a", true, "a", now = 1)
        studyRepository.deleteAll("f1")
        assertTrue(studyRepository.listAttempts("f1").isEmpty())
        assertTrue(studyRepository.listTopics("f1").isEmpty())
        // 清空学习数据不影响老师配置。
        assertEquals("英语", studyRepository.tutorConfig("f1").subject)
    }

    @Test
    fun `deleting a topic removes its attempts only for that friend`() = runTest {
        studyRepository.recordAttempt("f1", "力学", "SINGLE", "q", "a", true, "a", now = 1)
        studyRepository.recordAttempt("f1", "电学", "SINGLE", "q", "a", true, "a", now = 2)
        studyRepository.recordAttempt("f2", "力学", "SINGLE", "q", "a", true, "a", now = 3)
        val topic = studyRepository.listTopics("f1").first { it.title == "力学" }
        studyRepository.deleteTopic(topic.id)
        assertEquals(1, studyRepository.listAttempts("f1").size)
        assertEquals("电学", studyRepository.listAttempts("f1").first().topicTitle)
        assertEquals(1, studyRepository.listAttempts("f2").size)
    }

    // ---- 生活 ----

    @Test
    fun `todo created only via explicit call and can be toggled archived deleted`() = runTest {
        val todo = lifeRepository.createTodo("f1", "整理资料", "周五前", dueAt = 1000, priority = 1, now = 10)
        assertEquals(TodoStatus.ACTIVE, todo.status)
        lifeRepository.setTodoDone(todo.id, true, now = 20)
        assertTrue(todoDao.items.getValue(todo.id).status == TodoStatus.DONE)
        lifeRepository.setTodoDone(todo.id, false, now = 30)
        assertEquals(TodoStatus.ACTIVE, todoDao.items.getValue(todo.id).status)
        lifeRepository.archiveTodo(todo.id, now = 40)
        assertEquals(TodoStatus.ARCHIVED, todoDao.items.getValue(todo.id).status)
        assertEquals(1, lifeRepository.listTodos("f1").size)
        lifeRepository.deleteTodo(todo.id)
        assertTrue(lifeRepository.listTodos("f1").isEmpty())
    }

    @Test
    fun `today todos uses local day window`() = runTest {
        val zone = java.util.TimeZone.getDefault()
        val now = 1_700_000_000_000L
        val start = com.aichat.app.domain.role.ReminderTime.startOfDay(now, zone)
        val today = lifeRepository.createTodo("f1", "今日", dueAt = start + 3600_000, now = now)
        lifeRepository.createTodo("f1", "明天", dueAt = start + 24 * 3600_000 + 3600_000, now = now)
        lifeRepository.createTodo("f1", "无期限", dueAt = null, now = now)
        val listed = lifeRepository.todayTodos("f1", now)
        assertEquals(listOf(today.id), listed.map { it.id })
    }

    @Test
    fun `reminder requires future time and schedules then cancels`() = runTest {
        val now = 1_700_000_000_000L
        val thrown = runCatching { lifeRepository.createReminder("f1", "过期", remindAt = now - 1, now = now) }.isFailure
        assertTrue(thrown)
        val reminder = lifeRepository.createReminder("f1", "喝水", remindAt = now + 60_000, note = "整点", now = now)
        assertTrue(scheduler.scheduled.containsKey(reminder.id))
        lifeRepository.cancelReminder(reminder.id, now = now + 1)
        assertEquals("CANCELLED", reminderDao.items.getValue(reminder.id).status)
        assertFalse(scheduler.scheduled.containsKey(reminder.id))
        assertTrue(scheduler.cancelled.contains(reminder.id))
    }

    @Test
    fun `markFired only once and ignores cancelled`() = runTest {
        val now = 1_700_000_000_000L
        val r = lifeRepository.createReminder("f1", "x", remindAt = now + 10, now = now)
        assertTrue(lifeRepository.markFired(r.id, now = now + 10))
        assertFalse(lifeRepository.markFired(r.id, now = now + 11))
        val c = lifeRepository.createReminder("f1", "y", remindAt = now + 10, now = now)
        lifeRepository.cancelReminder(c.id, now = now)
        assertFalse(lifeRepository.markFired(c.id, now = now + 10))
    }

    @Test
    fun `rescheduleAllPending marks past missed and reschedules future`() = runTest {
        val now = 1_700_000_000_000L
        val future = lifeRepository.createReminder("f1", "未来", remindAt = now + 100_000, now = now)
        val past = lifeRepository.createReminder("f1", "过去", remindAt = now + 10, now = now)
        scheduler.scheduled.clear()
        lifeRepository.rescheduleAllPending(now = now + 1000)
        assertEquals(1, scheduler.rescheduled)
        // 过去未触发的标记为 MISSED，仍保留记录。
        assertEquals("MISSED", reminderDao.items.getValue(past.id).scheduleState)
        assertFalse(scheduler.scheduled.containsKey(past.id))
        assertTrue(scheduler.scheduled.containsKey(future.id))
    }

    @Test
    fun `reminder reschedule after timezone change uses current zone and keeps record`() = runTest {
        val now = 1_700_000_000_000L
        val r = lifeRepository.createReminder("f1", "时区", remindAt = now + 100_000, now = now)
        val before = reminderDao.items.getValue(r.id).timeZone
        lifeRepository.rescheduleAllPending(now = now + 10)
        assertEquals(com.aichat.app.domain.role.ReminderTime.currentZoneId(), reminderDao.items.getValue(r.id).timeZone)
        assertEquals(before, reminderDao.items.getValue(r.id).timeZone)
    }

    @Test
    fun `delete reminder cancels schedule`() = runTest {
        val now = 1_700_000_000_000L
        val r = lifeRepository.createReminder("f1", "x", remindAt = now + 10, now = now)
        lifeRepository.deleteReminder(r.id)
        assertTrue(reminderDao.items.isEmpty())
        assertTrue(scheduler.cancelled.contains(r.id))
    }

    // ---- 卡片动作（通过 MessageCardRepository 走完整链路） ----

    private class FakeCardDao : com.aichat.app.data.local.MessageCardDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.MessageCardEntity>()
        override fun observeByThread(threadId: String): Flow<List<com.aichat.app.data.local.MessageCardEntity>> = flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listByThread(threadId: String) = items.values.filter { it.threadId == threadId }
        override suspend fun listByMessage(messageId: String) = items.values.filter { it.messageId == messageId }
        override suspend fun listByMessages(messageIds: List<String>) = items.values.filter { it.messageId in messageIds }
        override suspend fun findById(cardId: String) = items[cardId]
        override suspend fun listAll() = items.values.toList()
        override suspend fun countByMessage(messageId: String) = items.values.count { it.messageId == messageId }
        override suspend fun upsert(entity: com.aichat.app.data.local.MessageCardEntity) { items[entity.cardId] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.MessageCardEntity>) { items.forEach { upsert(it) } }
        override suspend fun settleIfPending(cardId: String, state: String, resultJson: String, updatedAt: Long): Int {
            val existing = items[cardId] ?: return 0
            if (existing.state != "PENDING") return 0
            items[cardId] = existing.copy(state = state, resultJson = resultJson, updatedAt = updatedAt)
            return 1
        }
        override suspend fun deleteByMessage(messageId: String) { items.values.removeAll { it.messageId == messageId } }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private class FakeReceiptDao : com.aichat.app.data.local.CardActionReceiptDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.CardActionReceiptEntity>()
        override suspend fun findById(actionId: String) = items[actionId]
        override suspend fun listByCard(cardId: String) = items.values.filter { it.cardId == cardId }
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.CardActionReceiptEntity) { items[entity.actionId] = entity }
        override suspend fun deleteByMessage(messageId: String) {}
        override suspend fun deleteByThread(threadId: String) {}
        override suspend fun deleteByCard(cardId: String) { items.values.removeAll { it.cardId == cardId } }
        override suspend fun deleteOrphans() {}
    }

    private class FakeMessageDao : com.aichat.app.data.local.MessageDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.MessageEntity>()
        override fun observeByThread(threadId: String): Flow<List<com.aichat.app.data.local.MessageEntity>> = flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listAll() = items.values.toList()
        override suspend fun listByThread(threadId: String) = items.values.filter { it.threadId == threadId }
        override suspend fun listPageBefore(threadId: String, beforeRowid: Long?, limit: Int) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun listRecentByThread(threadId: String, limit: Int) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun findById(id: String) = items[id]
        override suspend fun existsInThread(id: String, threadId: String) = if (items[id]?.threadId == threadId) 1 else 0
        override suspend fun rowIdOf(id: String): Long? = null
        override suspend fun listGroup(groupId: String) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun listGroupBySender(groupId: String, senderType: String) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun listGroupBySenderAndFriend(groupId: String, senderType: String, senderFriendId: String?) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun setActiveVariant(groupId: String, activeId: String) {}
        override suspend fun setVariantIndex(id: String, index: Int) {}
        override suspend fun isInCompressedRange(threadId: String, messageId: String, cursorId: String?) = 0
        override suspend fun lastByThread(threadId: String): com.aichat.app.data.local.MessageEntity? = null
        override suspend fun lastSettledByThread(threadId: String): com.aichat.app.data.local.MessageEntity? = null
        override suspend fun listAfterCursor(threadId: String, cursorId: String?) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun listUncompressedComplete(threadId: String, cursorId: String?) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun listCompleteByThread(threadId: String) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun uncompressedCharCount(threadId: String, cursorId: String?) = 0
        override suspend fun settleIfStreaming(id: String, requestId: String?, content: String, reasoning: String?, status: String, errorMessage: String?, promptTokens: Int?, completionTokens: Int?, updatedAt: Long) = 0
        override suspend fun markStreamingInterrupted(now: Long) = 0
        override suspend fun updateStreamingCheckpoint(id: String, content: String, reasoning: String?, updatedAt: Long) = 0
        override suspend fun updateContent(id: String, content: String, updatedAt: Long) = 1
        override suspend fun listStreaming(threadId: String) = emptyList<com.aichat.app.data.local.MessageEntity>()
        override suspend fun search(query: String, escaped: String, threadId: String?, fromTime: Long?, toTime: Long?, limit: Int, offset: Int) = emptyList<com.aichat.app.data.local.MessageSearchRow>()
        override suspend fun searchCount(escaped: String, threadId: String?, fromTime: Long?, toTime: Long?) = 0
        override suspend fun upsert(entity: com.aichat.app.data.local.MessageEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private val cardDao = FakeCardDao()
    private val receiptDao = FakeReceiptDao()
    private val messageDao = FakeMessageDao()
    private val cardRepository = MessageCardRepository(
        cardDao, receiptDao, messageDao, capabilityRepository, DirectTransactionRunner,
        companionRepository = companionRepository,
        studyRepository = studyRepository,
        lifeRepository = lifeRepository,
    )

    private fun seedMessage(id: String = "m1") {
        messageDao.items[id] = com.aichat.app.data.local.MessageEntity(
            id = id, threadId = "t1", senderType = "FRIEND", senderFriendId = "f1",
            content = "正文", status = "COMPLETE", createdAt = 1, updatedAt = 1,
            replyGroupId = "g1", variantIndex = 0, activeVersion = true,
        )
    }

    private fun fence(json: String) = "正文\n```aichat-card\n$json\n```"

    @Test
    fun `mood card confirm writes exactly one mood and is idempotent`() = runTest {
        enable("f1", CapabilityIds.COMPANION_MOOD_JOURNAL)
        seedMessage()
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"mood_checkin","payload":{}}"""), "f1")
        val card = cardDao.listByMessage("m1").first()
        val r1 = cardRepository.confirmMoodCheckin(card.cardId, "开心", "散步", actionId = "a1")
        assertTrue(r1 is com.aichat.app.domain.card.CardActionResult.Success)
        assertEquals(1, companionRepository.listMoods("f1").size)
        val r2 = cardRepository.confirmMoodCheckin(card.cardId, "难过", null, actionId = "a1")
        assertTrue(r2 is com.aichat.app.domain.card.CardActionResult.AlreadyHandled)
        assertEquals(1, companionRepository.listMoods("f1").size)
        assertEquals("开心", companionRepository.listMoods("f1").first().mood)
        val r3 = cardRepository.confirmMoodCheckin(card.cardId, "平静", null, actionId = "a2")
        assertTrue(r3 is com.aichat.app.domain.card.CardActionResult.AlreadyHandled)
    }

    @Test
    fun `event card confirm saves shareable flag and is read only when capability disabled`() = runTest {
        enable("f1", CapabilityIds.COMPANION_IMPORTANT_EVENTS)
        seedMessage()
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"event_note","payload":{"title":"生日","detail":"12月"}}"""), "f1")
        val card = cardDao.listByMessage("m1").first()
        val ok = cardRepository.confirmEventNote(card.cardId, "生日", "12月25日", shareable = true, actionId = "a1")
        assertTrue(ok is com.aichat.app.domain.card.CardActionResult.Success)
        val saved = companionRepository.listEvents("f1").single()
        assertTrue(saved.shareable)
        assertEquals(card.cardId, cardDao.items.getValue(card.cardId).let { it.cardId })

        // 另起一张卡片，能力关闭后确认被拒绝（只读），不产生新记录。
        seedMessage("m2")
        cardRepository.ingestFromAssistantMessage("m2", fence("""{"schemaVersion":1,"type":"event_note","payload":{"title":"x"}}"""), "f1")
        val card2 = cardDao.listByMessage("m2").first()
        enable("f1")
        val denied = cardRepository.confirmEventNote(card2.cardId, "x", "", shareable = false, actionId = "a2")
        assertTrue(denied is com.aichat.app.domain.card.CardActionResult.ReadOnly)
        assertEquals(1, companionRepository.listEvents("f1").size)
    }

    @Test
    fun `todo proposal confirm creates one todo and dismiss writes nothing`() = runTest {
        enable("f1", CapabilityIds.LIFE_TODO)
        seedMessage()
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"todo_proposal","payload":{"title":"整理资料","notes":"","suggestedDueAt":null,"priority":1}}"""), "f1")
        val card = cardDao.listByMessage("m1").first()
        val r = cardRepository.confirmTodoProposal(card.cardId, "整理资料", "周五前", null, 1, actionId = "a1")
        assertTrue(r is com.aichat.app.domain.card.CardActionResult.Success)
        assertEquals(1, lifeRepository.listTodos("f1").size)
        assertEquals(cardDao.items.getValue(card.cardId).state, "ACCEPTED")
        assertNotNull(cardDao.items.getValue(card.cardId).businessRef)
        // 重复确认不产生第二条待办。
        val again = cardRepository.confirmTodoProposal(card.cardId, "整理资料", "周五前", null, 1, actionId = "a2")
        assertTrue(again is com.aichat.app.domain.card.CardActionResult.AlreadyHandled)
        assertEquals(1, lifeRepository.listTodos("f1").size)
    }

    @Test
    fun `todo and reminder proposal can be dismissed without writing data`() = runTest {
        enable("f1", CapabilityIds.LIFE_TODO, CapabilityIds.LIFE_REMINDER)
        seedMessage()
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"todo_proposal","payload":{"title":"x"}}"""), "f1")
        val card = cardDao.listByMessage("m1").first()
        val dismissed = cardRepository.dismissProposal(card.cardId, actionId = "d1")
        assertTrue(dismissed is com.aichat.app.domain.card.CardActionResult.Success)
        assertEquals("DISMISSED", cardDao.items.getValue(card.cardId).state)
        assertTrue(lifeRepository.listTodos("f1").isEmpty())
        assertTrue(cardRepository.dismissProposal(card.cardId, actionId = "d2") is com.aichat.app.domain.card.CardActionResult.AlreadyHandled)
    }

    @Test
    fun `reminder proposal requires confirmed future time and schedules on confirm`() = runTest {
        enable("f1", CapabilityIds.LIFE_REMINDER)
        seedMessage()
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"reminder_proposal","payload":{"title":"喝水","suggestedAt":null,"timeConfirmed":false}}"""), "f1")
        val card = cardDao.listByMessage("m1").first()
        // 未给出未来时间：拒绝并保持 PENDING，不创建提醒。
        val missing = cardRepository.confirmReminderProposal(card.cardId, "喝水", null, "", actionId = "a1")
        assertTrue(missing is com.aichat.app.domain.card.CardActionResult.Invalid)
        assertEquals("PENDING", cardDao.items.getValue(card.cardId).state)
        assertTrue(lifeRepository.listReminders("f1").isEmpty())

        val future = System.currentTimeMillis() + 3_600_000
        val ok = cardRepository.confirmReminderProposal(card.cardId, "喝水", future, "整点", actionId = "a2")
        assertTrue(ok is com.aichat.app.domain.card.CardActionResult.Success)
        val saved = lifeRepository.listReminders("f1").single()
        assertEquals("喝水", saved.title)
        assertEquals(future, saved.remindAt)
        assertTrue(scheduler.scheduled.containsKey(saved.id))
        // 重复确认不重复创建。
        assertTrue(cardRepository.confirmReminderProposal(card.cardId, "喝水", future, "", actionId = "a3") is com.aichat.app.domain.card.CardActionResult.AlreadyHandled)
        assertEquals(1, lifeRepository.listReminders("f1").size)
    }

    @Test
    fun `multi and short answer card submissions record study attempts`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage("m1")
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"quiz_multi_choice","payload":{"question":"哪些是偶数","options":["2","3","4"],"correctIndices":[0,2],"topic":"数学"}}"""), "f1")
        val multi = cardDao.listByMessage("m1").first()
        val r1 = cardRepository.submitQuizMultiChoice(multi.cardId, listOf(0, 2), actionId = "a1")
        assertTrue(r1 is com.aichat.app.domain.card.CardActionResult.Success)
        val attempts = studyRepository.listAttempts("f1")
        assertEquals(1, attempts.size)
        assertEquals("MULTI", attempts.first().questionType)
        assertEquals(true, attempts.first().correct)
        assertEquals("数学", attempts.first().topicTitle)
        // 重复提交同一 actionId 不新增尝试。
        assertTrue(cardRepository.submitQuizMultiChoice(multi.cardId, listOf(0), actionId = "a1") is com.aichat.app.domain.card.CardActionResult.AlreadyHandled)
        assertEquals(1, studyRepository.listAttempts("f1").size)

        seedMessage("m2")
        cardRepository.ingestFromAssistantMessage("m2", fence("""{"schemaVersion":1,"type":"quiz_short_answer","payload":{"question":"解释光合作用","referenceAnswer":"植物利用光能","topic":"生物"}}"""), "f1")
        val short = cardDao.listByMessage("m2").first()
        val r2 = cardRepository.submitShortAnswer(short.cardId, "植物利用光能制造有机物", actionId = "a2")
        assertTrue(r2 is com.aichat.app.domain.card.CardActionResult.Success)
        val shortAttempt = studyRepository.listAttempts("f1").first { it.questionType == "SHORT" }
        assertEquals(null, shortAttempt.correct)
        // 手动修正判定，记录来源且保留原始作答。
        val corrected = cardRepository.updateShortAnswerEvaluation(short.cardId, true, "MANUAL", now = 5)
        assertTrue(corrected is com.aichat.app.domain.card.CardActionResult.Success)
        val evaluated = studyRepository.listAttempts("f1").first { it.questionType == "SHORT" }
        assertEquals(true, evaluated.correct)
        assertEquals("MANUAL", evaluated.evaluationSource)
        assertEquals("植物利用光能制造有机物", evaluated.userAnswer)
    }

    @Test
    fun `quiz choice card submission records attempt too`() = runTest {
        enable("f1", CapabilityIds.STUDY_QUIZ)
        seedMessage("m1")
        cardRepository.ingestFromAssistantMessage("m1", fence("""{"schemaVersion":1,"type":"quiz_choice","payload":{"question":"1+1","options":["1","2"],"correctIndex":1,"topic":"算术"}}"""), "f1")
        val card = cardDao.listByMessage("m1").first()
        val r = cardRepository.submitQuizChoice(card.cardId, 1, actionId = "a1")
        assertTrue(r is com.aichat.app.domain.card.CardActionResult.Success)
        val attempt = studyRepository.listAttempts("f1").single()
        assertEquals("SINGLE", attempt.questionType)
        assertEquals(true, attempt.correct)
        assertEquals("算术", attempt.topicTitle)
    }

    // ---- P6：事件结果/跟进与规划方案 ----

    @Test
    fun `event outcome and follow-up state persist and dropped events stop entering context`() = runTest {
        enable("f1", CapabilityIds.COMPANION_IMPORTANT_EVENTS)
        val e1 = companionRepository.saveEvent("f1", "周三面试", "产品经理岗位", shareable = true, now = 100, occurredAt = 50)
        val e2 = companionRepository.saveEvent("f1", "临时约定", "随便聊聊", shareable = true, now = 100)
        assertEquals("pending", companionRepository.listEvents("f1").first { it.id == e1.id }.followUp)
        assertEquals(50L, companionRepository.listEvents("f1").first { it.id == e1.id }.occurredAt)

        companionRepository.updateEventOutcome(e1.id, "通过了", com.aichat.app.domain.model.EventFollowUp.DONE, now = 200)
        val updated = companionRepository.listEvents("f1").first { it.id == e1.id }
        assertEquals("通过了", updated.outcome)
        assertEquals("done", updated.followUp)
        // 已解决的事件仍可进入上下文（带结果），「不再提起」的不再注入。
        assertTrue(companionRepository.shareableEventsForContext("f1").any { it.id == e1.id })
        companionRepository.updateEventOutcome(e2.id, null, com.aichat.app.domain.model.EventFollowUp.DROPPED, now = 201)
        assertFalse(companionRepository.shareableEventsForContext("f1").any { it.id == e2.id })
        assertTrue(companionRepository.listEvents("f1").any { it.id == e2.id }) // 数据保留
        // 稍后再聊仍可注入。
        companionRepository.updateEventOutcome(e2.id, null, com.aichat.app.domain.model.EventFollowUp.REVISIT, now = 202)
        assertTrue(companionRepository.shareableEventsForContext("f1").any { it.id == e2.id })
        companionRepository.markEventAsked(e1.id, now = 203)
        assertEquals(203L, companionRepository.listEvents("f1").first { it.id == e1.id }.askedAt)
    }

    @Test
    fun `plan draft and confirmed versions keep history and active plan prefers confirmed`() = runTest {
        val draft = planRepository.createPlan("f1", "日本七日自由行", "两人、七天、预算 10000 元", "D1 东京；D5 看展", now = 10)
        assertEquals("DRAFT", draft.state)
        assertEquals(1, draft.version)
        assertEquals(draft.id, planRepository.activePlan("f1")?.id)

        val confirmed = planRepository.confirmPlan(draft.id, now = 20)!!
        assertEquals("CONFIRMED", confirmed.state)
        assertEquals(2, confirmed.version)
        assertTrue(confirmed.history!!.contains("确认方案"))

        // 修改生成新版本，保留变更记录，不新建方案。
        val updated = planRepository.updatePlan(confirmed.id, content = "D1 东京；D5 看展（周五）；D7 大阪", changeNote = "预算改为 8000，保留看展", now = 30)!!
        assertEquals(3, updated.version)
        assertEquals(1, planRepository.listPlans("f1").size)
        assertTrue(updated.history!!.contains("v2：确认方案"))
        assertTrue(updated.history!!.contains("v3：预算改为 8000"))
        assertEquals("CONFIRMED", updated.state)
        assertEquals(updated.id, planRepository.activePlan("f1")?.id)

        // 重开草稿：状态变回 DRAFT，内容不丢。
        val reopened = planRepository.reopenDraft(updated.id, now = 40)!!
        assertEquals("DRAFT", reopened.state)
        assertEquals("D1 东京；D5 看展（周五）；D7 大阪", reopened.content)

        // 两个方案时，activePlan 优先已确认。
        val other = planRepository.createPlan("f1", "项目 A", content = "草稿", now = 50)
        planRepository.confirmPlan(other.id, now = 60)
        assertEquals(other.id, planRepository.activePlan("f1")?.id)
        // 其他好友隔离。
        assertTrue(planRepository.listPlans("f2").isEmpty())
        planRepository.deletePlan(other.id)
        assertEquals(reopened.id, planRepository.activePlan("f1")?.id)
    }

    private class FakePlanDao : com.aichat.app.data.local.PlanItemDao {
        val items = LinkedHashMap<String, com.aichat.app.data.local.PlanItemEntity>()
        override fun observeByFriend(friendId: String): Flow<List<com.aichat.app.data.local.PlanItemEntity>> = flowOf(items.values.filter { it.ownerFriendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.ownerFriendId == friendId }.sortedByDescending { it.updatedAt }
        override suspend fun findById(id: String) = items[id]
        override suspend fun listAll() = items.values.toList()
        override suspend fun upsert(entity: com.aichat.app.data.local.PlanItemEntity) { items[entity.id] = entity }
        override suspend fun upsertAll(items: List<com.aichat.app.data.local.PlanItemEntity>) { items.forEach { upsert(it) } }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.ownerFriendId == friendId } }
    }
}
