package com.aichat.app.data.repository

import com.aichat.app.data.local.ReminderDao
import com.aichat.app.data.local.ReminderEntity
import com.aichat.app.data.local.TodoDao
import com.aichat.app.data.local.TodoItemEntity
import com.aichat.app.domain.model.Reminder
import com.aichat.app.domain.model.ReminderScheduleState
import com.aichat.app.domain.model.ReminderStatus
import com.aichat.app.domain.model.TodoItem
import com.aichat.app.domain.model.TodoStatus
import com.aichat.app.domain.role.ReminderScheduler
import com.aichat.app.domain.role.ReminderTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 生活管家数据（v0.6.0 / P4）：本地待办与提醒。
 * - 待办/提醒只在用户确认后创建；能力关闭不删除数据，面板仍可离线查看和编辑；
 * - 提醒时间必须由用户确认且晚于现在；相同 actionId 的重复确认由卡片仓库幂等保护；
 * - 调度只在本机排程通知，不触发模型请求；删除/取消时同步取消排程。
 */
@Singleton
class LifeRepository @Inject constructor(
    private val todoDao: TodoDao,
    private val reminderDao: ReminderDao,
    private val scheduler: ReminderScheduler,
) {
    fun observeTodos(friendId: String): Flow<List<TodoItem>> =
        todoDao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    fun observeReminders(friendId: String): Flow<List<Reminder>> =
        reminderDao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    suspend fun listTodos(friendId: String): List<TodoItem> = todoDao.listByFriend(friendId).map { it.toDomain() }

    suspend fun listReminders(friendId: String): List<Reminder> = reminderDao.listByFriend(friendId).map { it.toDomain() }

    suspend fun listRemindersAll(): List<Reminder> = reminderDao.listAll().map { it.toDomain() }

    suspend fun createTodo(
        friendId: String,
        title: String,
        notes: String = "",
        dueAt: Long? = null,
        priority: Int = 2,
        sourceMessageId: String? = null,
        reminderId: String? = null,
        now: Long = System.currentTimeMillis(),
    ): TodoItem {
        val entity = TodoItemEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            title = title.trim().take(80),
            notes = notes.trim().take(1000),
            status = TodoStatus.ACTIVE,
            priority = priority.coerceIn(1, 3),
            dueAt = dueAt?.takeIf { it > 0 },
            createdAt = now,
            updatedAt = now,
            sourceMessageId = sourceMessageId,
            reminderId = reminderId,
        )
        todoDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun updateTodo(
        id: String,
        title: String,
        notes: String,
        dueAt: Long?,
        priority: Int,
        now: Long = System.currentTimeMillis(),
    ) {
        val existing = todoDao.findById(id) ?: return
        todoDao.upsert(
            existing.copy(
                title = title.trim().take(80).ifEmpty { existing.title },
                notes = notes.trim().take(1000),
                dueAt = dueAt?.takeIf { it > 0 },
                priority = priority.coerceIn(1, 3),
                updatedAt = now,
            )
        )
    }

    /** 勾选完成/取消完成（完成状态往返不丢数据）。 */
    suspend fun setTodoDone(id: String, done: Boolean, now: Long = System.currentTimeMillis()) {
        val existing = todoDao.findById(id) ?: return
        val target = when {
            done -> TodoStatus.DONE
            existing.status == TodoStatus.ARCHIVED -> TodoStatus.ARCHIVED
            else -> TodoStatus.ACTIVE
        }
        todoDao.setStatus(id, target, if (done) now else null, now)
    }

    suspend fun archiveTodo(id: String, now: Long = System.currentTimeMillis()) {
        todoDao.setStatus(id, TodoStatus.ARCHIVED, todoDao.findById(id)?.completedAt, now)
    }

    suspend fun unarchiveTodo(id: String, now: Long = System.currentTimeMillis()) {
        todoDao.setStatus(id, TodoStatus.ACTIVE, null, now)
    }

    suspend fun deleteTodo(id: String) = todoDao.delete(id)

    suspend fun deleteAllTodos(friendId: String) = todoDao.deleteByFriend(friendId)

    /** 今日到期的未完成待办（按用户本地时区当天范围）。 */
    suspend fun todayTodos(friendId: String, now: Long = System.currentTimeMillis()): List<TodoItem> {
        val start = ReminderTime.startOfDay(now)
        val end = start + 24 * 60 * 60 * 1000L
        return listTodos(friendId).filter { it.status == TodoStatus.ACTIVE && it.dueAt != null && it.dueAt in start until end }
    }

    /**
     * 创建提醒并排程。remindAt 必须晚于 now；timeZone 记录用户本地时区，
     * 时区变化时调用 [rescheduleAllPending] 重新排程。
     */
    suspend fun createReminder(
        friendId: String,
        title: String,
        remindAt: Long,
        note: String = "",
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
    ): Reminder {
        val validAt = ReminderTime.validFuture(remindAt, now)
            ?: throw IllegalArgumentException("提醒时间需要晚于现在")
        val entity = ReminderEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            title = title.trim().take(80),
            note = note.trim().take(500),
            remindAt = validAt,
            timeZone = ReminderTime.currentZoneId(),
            status = ReminderStatus.SCHEDULED,
            scheduleState = ReminderScheduleState.SCHEDULED,
            createdAt = now,
            updatedAt = now,
            sourceMessageId = sourceMessageId,
        )
        reminderDao.upsert(entity)
        runCatching { scheduler.schedule(entity.toDomain()) }
        return entity.toDomain()
    }

    suspend fun updateReminder(
        id: String,
        title: String,
        remindAt: Long,
        note: String,
        now: Long = System.currentTimeMillis(),
    ): Reminder? {
        val existing = reminderDao.findById(id) ?: return null
        val validAt = ReminderTime.validFuture(remindAt, now) ?: return null
        val updated = existing.copy(
            title = title.trim().take(80).ifEmpty { existing.title },
            note = note.trim().take(500),
            remindAt = validAt,
            timeZone = ReminderTime.currentZoneId(),
            status = ReminderStatus.SCHEDULED,
            scheduleState = ReminderScheduleState.SCHEDULED,
            firedAt = null,
            updatedAt = now,
        )
        reminderDao.upsert(updated)
        runCatching { scheduler.schedule(updated.toDomain()) }
        return updated.toDomain()
    }

    suspend fun cancelReminder(id: String, now: Long = System.currentTimeMillis()) {
        val existing = reminderDao.findById(id) ?: return
        reminderDao.setStatus(id, ReminderStatus.CANCELLED, existing.scheduleState, now)
        runCatching { scheduler.cancel(id) }
    }

    /** 标记完成/已读（用户确认后）。 */
    suspend fun markReminderDone(id: String, now: Long = System.currentTimeMillis()) {
        val existing = reminderDao.findById(id) ?: return
        reminderDao.setStatus(id, ReminderStatus.DONE, existing.scheduleState, now)
        runCatching { scheduler.cancel(id) }
    }

    suspend fun deleteReminder(id: String) {
        reminderDao.delete(id)
        runCatching { scheduler.cancel(id) }
    }

    suspend fun deleteAllReminders(friendId: String) {
        reminderDao.listByFriend(friendId).forEach { runCatching { scheduler.cancel(it.id) } }
        reminderDao.deleteByFriend(friendId)
    }

    /**
     * 重新排程所有仍处于 SCHEDULED 的提醒（系统重启、时区变化或应用启动时调用）。
     * 已过去的提醒标记为 MISSED 并保留供用户查看，不自动删除。
     */
    suspend fun rescheduleAllPending(now: Long = System.currentTimeMillis()) {
        val scheduled = reminderDao.listScheduled()
        val (future, past) = scheduled.partition { it.remindAt > now }
        past.forEach { reminder ->
            reminderDao.upsert(
                reminder.copy(
                    scheduleState = ReminderScheduleState.MISSED,
                    updatedAt = now,
                )
            )
        }
        val valid = future.map { it.copy(timeZone = ReminderTime.currentZoneId(), updatedAt = now) }
        if (valid.isNotEmpty()) {
            reminderDao.upsertAll(valid)
            runCatching { scheduler.rescheduleAll(valid.map { it.toDomain() }) }
        }
    }

    /** 系统通知到点回调：原子标记 FIRED（已取消/已处理不会重复触发）。返回是否确实标记。 */
    suspend fun markFired(reminderId: String, now: Long = System.currentTimeMillis()): Boolean =
        reminderDao.markFired(reminderId, now, now) > 0

    private fun TodoItemEntity.toDomain() = TodoItem(
        id = id, ownerFriendId = ownerFriendId, title = title, notes = notes, status = status,
        priority = priority, dueAt = dueAt, createdAt = createdAt, updatedAt = updatedAt,
        completedAt = completedAt, sourceMessageId = sourceMessageId, reminderId = reminderId,
    )

    private fun ReminderEntity.toDomain() = Reminder(
        id = id, ownerFriendId = ownerFriendId, title = title, note = note, remindAt = remindAt,
        timeZone = timeZone, status = status, scheduleState = scheduleState,
        createdAt = createdAt, updatedAt = updatedAt, firedAt = firedAt, sourceMessageId = sourceMessageId,
    )
}
