package com.aichat.app.domain.role

import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.PlanState
import com.aichat.app.domain.model.PlanItem
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.TodoItem
import com.aichat.app.domain.model.TutorConfig

/** 当前会话使用资料的范围（P6-02）：决定哪些资料可以带入本次请求。 */
enum class ContextScope {
    /** 好友主私聊：人设、有效历史、已启用记忆及本次允许的记录。 */
    PRIMARY,
    /** 独立话题：自身历史；关闭共享记忆后不自动引用主会话的记忆、事件或方案。 */
    TOPIC,
    /** 群聊：当前发言角色的人设、群内对话；不自动带入私聊事件/日记/作答/待办。 */
    GROUP,
    /** 角色创建页试聊：只用草稿，不读任何正式资料。 */
    TRIAL;

    val canReadFriendRecords: Boolean get() = this == PRIMARY
    val canReadSharedEvents: Boolean get() = this == PRIMARY
    val canReadFriendMemories: Boolean get() = this == PRIMARY || this == TOPIC
}

/**
 * 一次请求的完整资料包：由 [ChatViewModel] 按 [ContextScope] 读取后交给 [RoleContextBuilder] 组合。
 * 各字段为空表示没有可用资料；[RoleContextBuilder] 只按范围与能力过滤后拼文本。
 */
data class RoleContextBundle(
    val scope: ContextScope,
    val enabledCapabilities: Set<String>,
    val tutorConfig: TutorConfig? = null,
    /** 允许进入上下文的重要事件（已按 shareable 过滤）。 */
    val shareableEvents: List<ImportantEvent> = emptyList(),
    /** 当前有效方案（已确认稿），独立话题关闭共享记忆时为空。 */
    val activePlan: PlanItem? = null,
    /** 今日到期的未完成待办（含无日期待办的单独说明）。 */
    val todos: List<TodoItem> = emptyList(),
    /** 学习进度相关答题记录（仅当前好友）。 */
    val studyAttempts: List<StudyAttempt> = emptyList(),
    /** 当前本地时间说明（见 [LocalTimePrompt]）。 */
    val timeText: String = "",
    /** 用户从「本次参考」中移除的资料 id（仅本次请求有效）。 */
    val excludedIds: Set<String> = emptySet(),
    /** 本轮显式指定要继续的事项类型（快捷入口选中时携带）。 */
    val focus: RoleFocus? = null,
)

/** 用户点击快捷入口时指定的「继续哪件事」：类型 + 目标记录 id（可空表示取最近一条）。 */
data class RoleFocus(
    val type: FocusType,
    val targetId: String? = null,
) {
    companion object {
        fun parse(raw: String?): RoleFocus? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(":", limit = 2)
            val type = FocusType.entries.firstOrNull { it.name == parts[0] } ?: return null
            return RoleFocus(type, parts.getOrNull(1)?.takeIf { it.isNotBlank() })
        }

        fun encode(focus: RoleFocus): String = listOfNotNull(focus.type.name, focus.targetId).joinToString(":")
    }
}

enum class FocusType(val label: String) {
    EVENT("重要事件"),
    PLAN("当前方案"),
    TODO("今日待办"),
    WEAK_STUDY("薄弱点"),
    LAST_ANSWER("上次练习"),
}

/** 「本轮参考」面板中的一条可移除条目（仅用于界面展示与单次排除）。 */
data class ContextReference(
    val id: String,
    val label: String,
    val summary: String,
    val category: String,
)

/** 本地时间说明：区分「昨天说的下周三」与「昨天发生的事」，不向模型泄露具体系统信息。 */
object LocalTimePrompt {

    /** 生成给模型的日期说明；now 使用设备本地时区。 */
    fun describe(now: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        fmt.timeZone = zone
        val weekday = java.text.SimpleDateFormat("EEEE", java.util.Locale.CHINA).apply { timeZone = zone }.format(java.util.Date(now))
        return "【当前时间】$weekday ${fmt.format(java.util.Date(now))}（设备本地时区 ${zone.id}）。\n" +
            "涉及「今天/明天/昨天/下周」等相对时间时，以这个时间为准理解；用户没有说明时不要臆测具体日期。"
    }

    /** 把事件/待办的发生或到期时间格式化为可读文本，供资料条目附带。 */
    fun dayLabel(epochMs: Long?, todayStart: Long, dayMs: Long = 24 * 60 * 60 * 1000L): String {
        if (epochMs == null || epochMs <= 0) return "未设日期"
        val day = ReminderTime.startOfDay(epochMs)
        return when (day) {
            todayStart -> "今天"
            todayStart + dayMs -> "明天"
            todayStart - dayMs -> "昨天"
            else -> {
                val fmt = java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault())
                fmt.format(java.util.Date(day))
            }
        }
    }
}
