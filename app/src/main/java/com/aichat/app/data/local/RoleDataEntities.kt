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
    indices = [Index(value = ["ownerFriendId"]), Index(value = ["followUp"])],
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
    /** 事件实际发生/约定时间（可空，默认取 createdAt）；用于区分「昨天说的下周三」。 */
    val occurredAt: Long? = null,
    /** 后续进展/结果（用户补充）。 */
    val outcome: String? = null,
    /** 跟进状态：pending（待跟进）/ done（已解决）/ revisit（稍后再聊）/ dropped（不再提起）。 */
    val followUp: String = "pending",
    /** 是否已被问及结果（用于避免重复追问）。 */
    val askedAt: Long? = null,
)

/** 生活/旅行规划：每个好友可有多个方案，区分草稿与已确认稿，保留可继续修改的当前版本。 */
@Entity(
    tableName = "plan_items",
    indices = [Index(value = ["ownerFriendId"]), Index(value = ["state"])],
)
data class PlanItemEntity(
    @PrimaryKey val id: String,
    val ownerFriendId: String,
    val title: String,
    /** 约束与目标（人数、日期、预算、必去地点等）。 */
    val constraints: String = "",
    /** 当前方案正文（可继续修改）。 */
    val content: String = "",
    /** DRAFT（草稿）/ CONFIRMED（已确认）。 */
    val state: String = "DRAFT",
    /** 版本号：每次确认/保存修改递增。 */
    val version: Int = 1,
    /** 最近一次变更说明（变更记录摘要）。 */
    val changeNote: String? = null,
    /** 变更历史（按版本追加的文本记录，供查看）。 */
    val history: String? = null,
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
