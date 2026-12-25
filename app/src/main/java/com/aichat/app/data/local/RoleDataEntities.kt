package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 贴心朋友：用户确认的心情日记（Room v10）。 */
@Entity(
    tableName = "mood_entries",
    indices = [Index(value = ["ownerFriendId"]), Index(value = ["entryDate"])],
)
data class MoodEntryEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val mood: String,
    val note: String? = null,
    val entryDate: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceMessageId: String? = null,
)

/** 贴心朋友：用户确认的重要事件/回忆（可逐条允许进入上下文）。 */
@Entity(
    tableName = "important_events",
    indices = [Index(value = ["ownerFriendId"])],
)
data class ImportantEventEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val title: String,
    val detail: String = "",
    val shareable: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceMessageId: String? = null,
)

/** 辅导老师：学习主题（按好友隔离）。 */
@Entity(
    tableName = "study_topics",
    indices = [Index(value = ["ownerFriendId"])],
)
data class StudyTopicEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val subject: String = "",
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 辅导老师：每次答题尝试（原样记录，不覆盖错误答案为正确）。 */
@Entity(
    tableName = "study_attempts",
    indices = [Index(value = ["ownerFriendId"]), Index(value = ["topicId"])],
)
data class StudyAttemptEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val topicId: String?,
    val topicTitle: String = "",
    val questionType: String,
    val question: String,
    val userAnswer: String,
    val correct: Boolean? = null,
    val correctAnswer: String = "",
    val explanation: String = "",
    val evaluationSource: String = "LOCAL",
    val createdAt: Long,
    val sourceMessageId: String? = null,
)

/** 生活管家：本地待办。 */
@Entity(
    tableName = "todo_items",
    indices = [Index(value = ["ownerFriendId"]), Index(value = ["status"])],
)
data class TodoItemEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val title: String,
    val notes: String = "",
    val status: String = "ACTIVE",
    val priority: Int = 2,
    val dueAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val sourceMessageId: String? = null,
    val reminderId: String? = null,
)

/** 生活管家：本地提醒（非精确调度，受系统后台限制）。 */
@Entity(
    tableName = "reminders",
    indices = [Index(value = ["ownerFriendId"]), Index(value = ["status"])],
)
data class ReminderEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val title: String,
    val note: String = "",
    val remindAt: Long,
    val timeZone: String = "",
    val status: String = "SCHEDULED",
    val scheduleState: String = "SCHEDULED",
    val createdAt: Long,
    val updatedAt: Long,
    val firedAt: Long? = null,
    val sourceMessageId: String? = null,
)
