package com.aichat.app.data.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aichat.app.MainActivity
import com.aichat.app.R
import com.aichat.app.data.repository.LifeRepository
import com.aichat.app.domain.model.Reminder
import com.aichat.app.domain.model.ReminderStatus
import com.aichat.app.domain.role.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android 本地提醒调度（非精确）：
 * - 使用 AlarmManager.setAndAllowWhileIdle（RTC_WAKEUP）尽量在到点时提醒；
 *   系统可能延迟，不承诺精确闹钟，也不使用常驻服务/前台服务；
 * - 到点只发本地通知（需要用户授权 POST_NOTIFICATIONS；被拒绝时提醒仍保存在本地列表）；
 * - 不调用任何模型接口；不申请日历/通讯录权限。
 */
@Singleton
class AndroidReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : ReminderScheduler {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun schedule(reminder: Reminder) {
        if (reminder.status != ReminderStatus.SCHEDULED) return
        val manager = alarmManager ?: return
        val pendingIntent = alarmPendingIntent(reminder.id)
        val triggerAt = reminder.remindAt
        runCatching {
            // 非精确调度：用户可选择关闭电池优化或接受系统延迟。
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    override fun cancel(reminderId: String) {
        runCatching { alarmManager?.cancel(alarmPendingIntent(reminderId)) }
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId(reminderId)) }
    }

    override fun rescheduleAll(reminders: List<Reminder>) {
        runCatching { alarmManager?.cancelOrphanedAlarms(context) }
        reminders.forEach { schedule(it) }
    }

    private fun alarmPendingIntent(reminderId: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminderId)
            // 每个提醒独立 data，确保 PendingIntent 不互相覆盖。
            data = android.net.Uri.parse("aichat://reminder/$reminderId")
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, reminderId.hashCode(), intent, flags)
    }

    companion object {
        const val CHANNEL_ID = "aichat_reminders"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AI 好友本地提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "用户确认设置的本地提醒，仅在到点通知，不触发模型请求" }
            manager.createNotificationChannel(channel)
        }

        fun notificationId(reminderId: String): Int = reminderId.hashCode() and 0x7fffffff
    }
}

/** 提醒到点接收器：标记 FIRED 并展示本地通知；不调用网络/模型。 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_FIRE) return
        val id = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? com.aichat.app.AiChatApplication)?.lifeRepository
                val reminder = repo?.let {
                    val fired = it.markFired(id)
                    if (!fired) return@launch
                    it.listRemindersAll().firstOrNull { r -> r.id == id }
                }
                // 即使仓库不可用（极少数进程重建竞态），也尽力展示标题未知的通知前先查询；
                // 若没有提醒数据则不发通知，避免幽灵通知。
                if (reminder == null) return@launch
                showNotification(context, reminder)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showNotification(context: Context, reminder: Reminder) {
        AndroidReminderScheduler.ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = reminder.note.ifBlank { "到点提醒" }
        val notification = NotificationCompat.Builder(context, AndroidReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(reminder.title.ifBlank { "本地提醒" })
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(AndroidReminderScheduler.notificationId(reminder.id), notification)
        }
    }

    companion object {
        const val ACTION_FIRE = "com.aichat.app.action.REMINDER_FIRE"
        const val EXTRA_REMINDER_ID = "reminder_id"
    }
}

/** 系统重启或时区/时间变化后重新排程（仍只调度未取消提醒，不创建新记录）。 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
            )
        ) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? com.aichat.app.AiChatApplication
                app?.lifeRepository?.rescheduleAllPending()
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** 取消所有不存在的旧 alarm（简单做法：按当前已排程重新 set，旧 PendingIntent 同 id 会被更新覆盖）。 */
private fun AlarmManager.cancelOrphanedAlarms(context: Context) {
    // 由于重排按当前提醒列表 set 且 PendingIntent 以 reminderId 决定，这里无需额外取消；
    // 已取消/删除的提醒在 cancel/delete 时已单独 cancel。保留函数便于未来清理。
}
