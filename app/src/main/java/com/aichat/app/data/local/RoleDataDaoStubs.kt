package com.aichat.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** 角色业务数据 DAO 的默认空实现：只用于不关心这些数据的测试构造，生产由 Hilt 注入真实 DAO。 */
object RoleDataDaoStubs {
    fun moodEntryDao(): MoodEntryDao = object : MoodEntryDao {
        override fun observeByFriend(friendId: String): Flow<List<MoodEntryEntity>> = emptyFlow()
        override suspend fun listByFriend(friendId: String): List<MoodEntryEntity> = emptyList()
        override suspend fun findById(id: String): MoodEntryEntity? = null
        override suspend fun listAll(): List<MoodEntryEntity> = emptyList()
        override suspend fun upsert(entity: MoodEntryEntity) {}
        override suspend fun upsertAll(items: List<MoodEntryEntity>) {}
        override suspend fun update(entity: MoodEntryEntity) {}
        override suspend fun delete(id: String) {}
        override suspend fun deleteByFriend(friendId: String) {}
    }

    fun importantEventDao(): ImportantEventDao = object : ImportantEventDao {
        override fun observeByFriend(friendId: String): Flow<List<ImportantEventEntity>> = emptyFlow()
        override suspend fun listByFriend(friendId: String): List<ImportantEventEntity> = emptyList()
        override suspend fun listShareableByFriend(friendId: String): List<ImportantEventEntity> = emptyList()
        override suspend fun findById(id: String): ImportantEventEntity? = null
        override suspend fun listAll(): List<ImportantEventEntity> = emptyList()
        override suspend fun upsert(entity: ImportantEventEntity) {}
        override suspend fun upsertAll(items: List<ImportantEventEntity>) {}
        override suspend fun setShareable(id: String, shareable: Boolean, now: Long) {}
        override suspend fun setOutcome(id: String, outcome: String?, followUp: String, now: Long) {}
        override suspend fun markAsked(id: String, now: Long) {}
        override suspend fun delete(id: String) {}
        override suspend fun deleteByFriend(friendId: String) {}
    }

    fun planItemDao(): PlanItemDao = object : PlanItemDao {
        override fun observeByFriend(friendId: String): Flow<List<PlanItemEntity>> = emptyFlow()
        override suspend fun listByFriend(friendId: String): List<PlanItemEntity> = emptyList()
        override suspend fun findById(id: String): PlanItemEntity? = null
        override suspend fun listAll(): List<PlanItemEntity> = emptyList()
        override suspend fun upsert(entity: PlanItemEntity) {}
        override suspend fun upsertAll(items: List<PlanItemEntity>) {}
        override suspend fun delete(id: String) {}
        override suspend fun deleteByFriend(friendId: String) {}
    }

    fun studyDao(): StudyDao = object : StudyDao {
        override fun observeTopics(friendId: String): Flow<List<StudyTopicEntity>> = emptyFlow()
        override fun observeAttempts(friendId: String): Flow<List<StudyAttemptEntity>> = emptyFlow()
        override suspend fun listTopics(friendId: String): List<StudyTopicEntity> = emptyList()
        override suspend fun listAttempts(friendId: String): List<StudyAttemptEntity> = emptyList()
        override suspend fun listAttemptsByTopic(topicId: String): List<StudyAttemptEntity> = emptyList()
        override suspend fun findTopic(id: String): StudyTopicEntity? = null
        override suspend fun findTopicByTitle(friendId: String, title: String): StudyTopicEntity? = null
        override suspend fun listAllTopics(): List<StudyTopicEntity> = emptyList()
        override suspend fun listAllAttempts(): List<StudyAttemptEntity> = emptyList()
        override suspend fun upsertTopic(entity: StudyTopicEntity) {}
        override suspend fun upsertTopics(items: List<StudyTopicEntity>) {}
        override suspend fun upsertAttempt(entity: StudyAttemptEntity) {}
        override suspend fun upsertAttempts(items: List<StudyAttemptEntity>) {}
        override suspend fun updateAttemptResult(id: String, correct: Boolean?, answer: String, source: String, explanation: String) {}
        override suspend fun deleteAttemptsByTopic(topicId: String) {}
        override suspend fun deleteTopic(id: String) {}
        override suspend fun deleteAttempt(id: String) {}
        override suspend fun deleteAttemptsByFriend(friendId: String) {}
        override suspend fun deleteTopicsByFriend(friendId: String) {}
    }

    fun todoDao(): TodoDao = object : TodoDao {
        override fun observeByFriend(friendId: String): Flow<List<TodoItemEntity>> = emptyFlow()
        override suspend fun listByFriend(friendId: String): List<TodoItemEntity> = emptyList()
        override suspend fun findById(id: String): TodoItemEntity? = null
        override suspend fun listAll(): List<TodoItemEntity> = emptyList()
        override suspend fun upsert(entity: TodoItemEntity) {}
        override suspend fun upsertAll(items: List<TodoItemEntity>) {}
        override suspend fun setStatus(id: String, status: String, completedAt: Long?, now: Long) {}
        override suspend fun delete(id: String) {}
        override suspend fun deleteByFriend(friendId: String) {}
    }

    fun reminderDao(): ReminderDao = object : ReminderDao {
        override fun observeByFriend(friendId: String): Flow<List<ReminderEntity>> = emptyFlow()
        override suspend fun listByFriend(friendId: String): List<ReminderEntity> = emptyList()
        override suspend fun findById(id: String): ReminderEntity? = null
        override suspend fun listScheduled(): List<ReminderEntity> = emptyList()
        override suspend fun listAll(): List<ReminderEntity> = emptyList()
        override suspend fun upsert(entity: ReminderEntity) {}
        override suspend fun upsertAll(items: List<ReminderEntity>) {}
        override suspend fun setStatus(id: String, status: String, scheduleState: String, now: Long) {}
        override suspend fun markFired(id: String, firedAt: Long, now: Long): Int = 0
        override suspend fun delete(id: String) {}
        override suspend fun deleteByFriend(friendId: String) {}
    }
}
