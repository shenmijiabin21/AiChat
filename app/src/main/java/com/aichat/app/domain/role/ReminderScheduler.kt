package com.aichat.app.domain.role

import com.aichat.app.domain.model.Reminder

/**
 * 本地提醒调度抽象：生产环境用 AlarmManager + 通知；单元测试用假实现。
 * 提醒为非精确调度（setAndAllowWhileIdle / set），受系统后台限制，不保证精确到秒；
 * 提醒到点只展示本地通知，不自动触发模型请求。
 */
interface ReminderScheduler {
    /** 为该提醒排程（id 作为请求码/通知 id 的稳定来源）。 */
    fun schedule(reminder: Reminder)
    /** 取消该提醒的排程。 */
    fun cancel(reminderId: String)
    /** 系统重启/时区变化后重新排程所有未取消提醒。 */
    fun rescheduleAll(reminders: List<Reminder>)
}
