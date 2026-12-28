package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MoodEntryDao {
    @Query("SELECT * FROM mood_entries WHERE ownerFriendId = :friendId ORDER BY entryDate DESC, createdAt DESC")
    fun observeByFriend(friendId: String): Flow<List<MoodEntryEntity>>

    @Query("SELECT * FROM mood_entries WHERE ownerFriendId = :friendId ORDER BY entryDate DESC, createdAt DESC")
    suspend fun listByFriend(friendId: String): List<MoodEntryEntity>

    @Query("SELECT * FROM mood_entries WHERE id = :id")
    suspend fun findById(id: String): MoodEntryEntity?

    @Query("SELECT * FROM mood_entries")
    suspend fun listAll(): List<MoodEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MoodEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MoodEntryEntity>)

    @Update
    suspend fun update(entity: MoodEntryEntity)

    @Query("DELETE FROM mood_entries WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM mood_entries WHERE ownerFriendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}

@Dao
interface ImportantEventDao {
    @Query("SELECT * FROM important_events WHERE ownerFriendId = :friendId ORDER BY createdAt DESC")
    fun observeByFriend(friendId: String): Flow<List<ImportantEventEntity>>

    @Query("SELECT * FROM important_events WHERE ownerFriendId = :friendId ORDER BY createdAt DESC")
    suspend fun listByFriend(friendId: String): List<ImportantEventEntity>

    @Query("SELECT * FROM important_events WHERE ownerFriendId = :friendId AND shareable = 1 ORDER BY createdAt DESC")
    suspend fun listShareableByFriend(friendId: String): List<ImportantEventEntity>

    @Query("SELECT * FROM important_events WHERE id = :id")
    suspend fun findById(id: String): ImportantEventEntity?

    @Query("SELECT * FROM important_events")
    suspend fun listAll(): List<ImportantEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ImportantEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ImportantEventEntity>)

    @Query("UPDATE important_events SET shareable = :shareable, updatedAt = :now WHERE id = :id")
    suspend fun setShareable(id: String, shareable: Boolean, now: Long)

    @Query("UPDATE important_events SET outcome = :outcome, followUp = :followUp, updatedAt = :now WHERE id = :id")
    suspend fun setOutcome(id: String, outcome: String?, followUp: String, now: Long)

    @Query("UPDATE important_events SET askedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun markAsked(id: String, now: Long)

    @Query("DELETE FROM important_events WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM important_events WHERE ownerFriendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}

@Dao
interface PlanItemDao {
    @Query("SELECT * FROM plan_items WHERE ownerFriendId = :friendId ORDER BY updatedAt DESC")
    fun observeByFriend(friendId: String): Flow<List<PlanItemEntity>>

    @Query("SELECT * FROM plan_items WHERE ownerFriendId = :friendId ORDER BY updatedAt DESC")
    suspend fun listByFriend(friendId: String): List<PlanItemEntity>

    @Query("SELECT * FROM plan_items WHERE id = :id")
    suspend fun findById(id: String): PlanItemEntity?

    @Query("SELECT * FROM plan_items")
    suspend fun listAll(): List<PlanItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PlanItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PlanItemEntity>)

    @Query("DELETE FROM plan_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM plan_items WHERE ownerFriendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}

@Dao
interface StudyDao {
    @Query("SELECT * FROM study_topics WHERE ownerFriendId = :friendId ORDER BY updatedAt DESC")
    fun observeTopics(friendId: String): Flow<List<StudyTopicEntity>>

    @Query("SELECT * FROM study_attempts WHERE ownerFriendId = :friendId ORDER BY createdAt DESC")
    fun observeAttempts(friendId: String): Flow<List<StudyAttemptEntity>>

    @Query("SELECT * FROM study_topics WHERE ownerFriendId = :friendId ORDER BY updatedAt DESC")
    suspend fun listTopics(friendId: String): List<StudyTopicEntity>

    @Query("SELECT * FROM study_attempts WHERE ownerFriendId = :friendId ORDER BY createdAt DESC")
    suspend fun listAttempts(friendId: String): List<StudyAttemptEntity>

    @Query("SELECT * FROM study_attempts WHERE topicId = :topicId ORDER BY createdAt DESC")
    suspend fun listAttemptsByTopic(topicId: String): List<StudyAttemptEntity>

    @Query("SELECT * FROM study_topics WHERE id = :id")
    suspend fun findTopic(id: String): StudyTopicEntity?

    @Query("SELECT * FROM study_topics WHERE ownerFriendId = :friendId AND title = :title LIMIT 1")
    suspend fun findTopicByTitle(friendId: String, title: String): StudyTopicEntity?

    @Query("SELECT * FROM study_topics")
    suspend fun listAllTopics(): List<StudyTopicEntity>

    @Query("SELECT * FROM study_attempts")
    suspend fun listAllAttempts(): List<StudyAttemptEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopic(entity: StudyTopicEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopics(items: List<StudyTopicEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttempt(entity: StudyAttemptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttempts(items: List<StudyAttemptEntity>)

    @Query("UPDATE study_attempts SET correct = :correct, userAnswer = :answer, evaluationSource = :source, explanation = :explanation WHERE id = :id")
    suspend fun updateAttemptResult(id: String, correct: Boolean?, answer: String, source: String, explanation: String)

    @Query("DELETE FROM study_attempts WHERE topicId = :topicId")
    suspend fun deleteAttemptsByTopic(topicId: String)

    @Query("DELETE FROM study_topics WHERE id = :id")
    suspend fun deleteTopic(id: String)

    @Query("DELETE FROM study_attempts WHERE id = :id")
    suspend fun deleteAttempt(id: String)

    @Query("DELETE FROM study_attempts WHERE ownerFriendId = :friendId")
    suspend fun deleteAttemptsByFriend(friendId: String)

    @Query("DELETE FROM study_topics WHERE ownerFriendId = :friendId")
    suspend fun deleteTopicsByFriend(friendId: String)
}

@Dao
interface TodoDao {
    @Query("SELECT * FROM todo_items WHERE ownerFriendId = :friendId ORDER BY CASE status WHEN 'ACTIVE' THEN 0 WHEN 'DONE' THEN 1 ELSE 2 END, priority ASC, createdAt DESC")
    fun observeByFriend(friendId: String): Flow<List<TodoItemEntity>>

    @Query("SELECT * FROM todo_items WHERE ownerFriendId = :friendId ORDER BY createdAt DESC")
    suspend fun listByFriend(friendId: String): List<TodoItemEntity>

    @Query("SELECT * FROM todo_items WHERE id = :id")
    suspend fun findById(id: String): TodoItemEntity?

    @Query("SELECT * FROM todo_items")
    suspend fun listAll(): List<TodoItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TodoItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TodoItemEntity>)

    @Query("UPDATE todo_items SET status = :status, completedAt = :completedAt, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: String, status: String, completedAt: Long?, now: Long)

    @Query("DELETE FROM todo_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM todo_items WHERE ownerFriendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE ownerFriendId = :friendId ORDER BY remindAt ASC")
    fun observeByFriend(friendId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE ownerFriendId = :friendId ORDER BY remindAt ASC")
    suspend fun listByFriend(friendId: String): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun findById(id: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE status = 'SCHEDULED' ORDER BY remindAt ASC")
    suspend fun listScheduled(): List<ReminderEntity>

    @Query("SELECT * FROM reminders")
    suspend fun listAll(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReminderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ReminderEntity>)

    @Query("UPDATE reminders SET status = :status, scheduleState = :scheduleState, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: String, status: String, scheduleState: String, now: Long)

    @Query("UPDATE reminders SET firedAt = :firedAt, status = 'FIRED', updatedAt = :now WHERE id = :id AND status = 'SCHEDULED'")
    suspend fun markFired(id: String, firedAt: Long, now: Long): Int

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM reminders WHERE ownerFriendId = :friendId")
    suspend fun deleteByFriend(friendId: String)
}
