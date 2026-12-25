package com.aichat.app.domain.role

/** 解析用户输入时间的结果（避免与 kotlin.Result 的 Success/Failure 内部类冲突）。 */
sealed interface ParsedTime {
    data class Ok(val at: Long) : ParsedTime
    data class Error(val message: String) : ParsedTime
}

/**
 * 提醒/日期相关纯规则：
 * - 提醒必须由用户确认明确的未来时间才创建，禁止模型猜测关键时间后静默创建；
 * - 「今天/明天」按用户当前时区解释，不在 UTC 上硬编码。
 */
object ReminderTime {

    const val MIN_LEAD_MS = 0L

    /** 用户确认的时间必须严格晚于当前；返回 null 表示时间早于/等于现在或未设置。 */
    fun validFuture(remindAt: Long?, now: Long): Long? =
        remindAt?.takeIf { it > now + MIN_LEAD_MS }

    /** 提醒文本展示的时间格式（本地时区）。 */
    fun display(remindAt: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        fmt.timeZone = zone
        return fmt.format(java.util.Date(remindAt))
    }

    /** 用于测试/排序的日期零点（用户时区）。 */
    fun startOfDay(epochMs: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long {
        val cal = java.util.Calendar.getInstance(zone, java.util.Locale.getDefault())
        cal.timeInMillis = epochMs
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** 把用户输入的 yyyy-MM-dd HH:mm 解析为毫秒（按给定时区）；格式错误返回 null。 */
    fun parseLocal(input: String, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd")
        patterns.forEach { pattern ->
            val fmt = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault())
            fmt.isLenient = false
            fmt.timeZone = zone
            val parsed = runCatching { fmt.parse(text) }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }

    /** 解析日期时间输入并与当前比较；无效/已过去返回错误文案。 */
    fun parseUserTime(
        input: String,
        now: Long,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): ParsedTime {
        val parsed = parseLocal(input, zone)
            ?: return ParsedTime.Error("时间格式不正确（如 2026-12-31 09:00）")
        if (parsed <= now) return ParsedTime.Error("提醒时间需要晚于现在")
        return ParsedTime.Ok(parsed)
    }

    /** 当前时区 id（如 Asia/Shanghai）。 */
    fun currentZoneId(): String = java.util.TimeZone.getDefault().id
}
