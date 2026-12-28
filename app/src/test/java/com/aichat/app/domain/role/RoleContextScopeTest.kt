package com.aichat.app.domain.role

import com.aichat.app.domain.model.EventFollowUp
import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.PlanItem
import com.aichat.app.domain.model.PlanState
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.TodoItem
import com.aichat.app.domain.model.TodoStatus
import com.aichat.app.domain.model.TutorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class RoleContextScopeTest {

    private val now = ReminderTime.parseLocal("2026-12-30 10:00", TimeZone.getTimeZone("Asia/Shanghai"))!!
    private val todayStart = ReminderTime.startOfDay(now, TimeZone.getTimeZone("Asia/Shanghai"))
    private val dayMs = 24 * 60 * 60 * 1000L

    private fun event(
        id: String,
        title: String,
        shareable: Boolean = true,
        followUp: String = EventFollowUp.PENDING,
        outcome: String? = null,
        occurredAt: Long? = todayStart - dayMs,
    ) = ImportantEvent(
        id = id, ownerFriendId = "f1", title = title, detail = "详情", shareable = shareable,
        createdAt = todayStart - dayMs, updatedAt = todayStart - dayMs,
        occurredAt = occurredAt, outcome = outcome, followUp = followUp,
    )

    private fun todo(id: String, title: String, dueAt: Long?, status: String = TodoStatus.ACTIVE, priority: Int = 2) =
        TodoItem(id = id, ownerFriendId = "f1", title = title, status = status, dueAt = dueAt, priority = priority, createdAt = 1, updatedAt = 1)

    private fun attempt(id: String, topic: String, correct: Boolean?, type: String = "SINGLE") =
        StudyAttempt(
            id = id, ownerFriendId = "f1", topicId = null, topicTitle = topic, questionType = type,
            question = "$topic 题目", userAnswer = "我的答案", correct = correct, correctAnswer = "标准答案",
            explanation = "解析内容", createdAt = 1,
        )

    private val plan = PlanItem(
        id = "pl1", ownerFriendId = "f1", title = "日本七日自由行", constraints = "两人、七天、预算 10000 元，保留周五看展",
        content = "D1 东京，D5 看展，D7 大阪", state = PlanState.CONFIRMED, version = 2, changeNote = "保留看展",
        createdAt = 1, updatedAt = 2,
    )

    @Test
    fun `time prompt uses local date and explains relative words`() {
        val text = LocalTimePrompt.describe(now, TimeZone.getTimeZone("Asia/Shanghai"))
        assertTrue(text.contains("2026-12-30 10:00"))
        assertTrue(text.contains("Asia/Shanghai"))
        assertTrue(text.contains("今天/明天/昨天/下周"))
        assertEquals("今天", LocalTimePrompt.dayLabel(todayStart + 3600_000, todayStart, dayMs))
        assertEquals("明天", LocalTimePrompt.dayLabel(todayStart + dayMs + 3600_000, todayStart, dayMs))
        assertEquals("昨天", LocalTimePrompt.dayLabel(todayStart - dayMs + 3600_000, todayStart, dayMs))
    }

    @Test
    fun `primary scope includes events todos plan and study progress`() {
        val bundle = RoleContextBundle(
            scope = ContextScope.PRIMARY,
            enabledCapabilities = setOf(
                CapabilityIds.COMPANION_IMPORTANT_EVENTS, CapabilityIds.LIFE_TODO,
                CapabilityIds.LIFE_PLAN, CapabilityIds.STUDY_PROGRESS, CapabilityIds.STUDY_EXPLAIN,
            ),
            tutorConfig = TutorConfig(subject = "英语", quizCount = 3),
            shareableEvents = listOf(
                event("e1", "周三面试", followUp = EventFollowUp.PENDING),
                event("e2", "旧约定", followUp = EventFollowUp.DROPPED),
                event("e3", "未授权隐私", shareable = false),
            ),
            activePlan = plan,
            todos = listOf(
                todo("t1", "交报告", todayStart + 3600_000, priority = 1),
                todo("t2", "已完成的事", todayStart, status = TodoStatus.DONE),
                todo("t3", "无期限的事", null),
                todo("t4", "明天的会", todayStart + dayMs + 3600_000),
            ),
            studyAttempts = listOf(
                attempt("a1", "时态", false), attempt("a2", "时态", false),
                attempt("a3", "时态", true), attempt("a4", "完形", null),
            ),
            timeText = LocalTimePrompt.describe(now, TimeZone.getTimeZone("Asia/Shanghai")),
        )
        val text = RoleContextBuilder.composeBundle(bundle, todayStart)
        assertTrue(text.contains("【当前时间】"))
        assertTrue(text.contains("科目：英语"))
        assertTrue(text.contains("周三面试"))
        assertTrue(text.contains("尚未确认结果"))
        assertFalse(text.contains("旧约定"))
        assertFalse(text.contains("未授权隐私"))
        assertTrue(text.contains("日本七日自由行"))
        assertTrue(text.contains("已确认"))
        assertTrue(text.contains("交报告"))
        assertTrue(text.contains("今天已到期且未完成：1 项"))
        assertFalse(text.contains("已完成的事"))
        assertTrue(text.contains("无期限的事"))
        assertTrue(text.contains("未设日期"))
        assertTrue(text.contains("明天的会"))
        assertTrue(text.contains("薄弱点（建议复习）：时态"))
        assertTrue(text.contains("尚未判定的题目"))
        assertTrue(text.contains("完形"))
        assertFalse(text.contains("教材第"))
    }

    @Test
    fun `topic without shared memories excludes personal records but keeps tutor settings`() {
        val bundle = RoleContextBundle(
            scope = ContextScope.TOPIC,
            enabledCapabilities = setOf(
                CapabilityIds.COMPANION_IMPORTANT_EVENTS, CapabilityIds.LIFE_TODO,
                CapabilityIds.LIFE_PLAN, CapabilityIds.STUDY_PROGRESS, CapabilityIds.STUDY_EXPLAIN,
            ),
            tutorConfig = TutorConfig(subject = "数学"),
            shareableEvents = listOf(event("e1", "不应出现的事件")),
            activePlan = plan,
            todos = listOf(todo("t1", "不应出现的待办", todayStart)),
            studyAttempts = listOf(attempt("a1", "分数", false)),
            timeText = "【当前时间】x",
        )
        val text = RoleContextBuilder.composeBundle(bundle, todayStart)
        assertTrue(text.contains("【当前时间】"))
        assertFalse(text.contains("不应出现的事件"))
        assertFalse(text.contains("不应出现的待办"))
        assertFalse(text.contains("日本七日自由行"))
        assertFalse(text.contains("薄弱点"))
        // 教学设置不是用户私密记录，话题中保留（由调用方决定是否传 tutorConfig）。
        assertTrue(text.contains("科目：数学"))
    }

    @Test
    fun `group scope never includes private events todos progress or plan`() {
        val bundle = RoleContextBundle(
            scope = ContextScope.GROUP,
            enabledCapabilities = setOf(
                CapabilityIds.COMPANION_IMPORTANT_EVENTS, CapabilityIds.LIFE_TODO,
                CapabilityIds.LIFE_PLAN, CapabilityIds.STUDY_PROGRESS,
            ),
            shareableEvents = listOf(event("e1", "私聊事件")),
            activePlan = plan,
            todos = listOf(todo("t1", "私聊待办", todayStart)),
            studyAttempts = listOf(attempt("a1", "分数", false)),
            timeText = "【当前时间】x",
        )
        val text = RoleContextBuilder.composeBundle(bundle, todayStart)
        assertTrue(text.contains("【当前时间】"))
        assertFalse(text.contains("私聊事件"))
        assertFalse(text.contains("私聊待办"))
        assertFalse(text.contains("日本七日自由行"))
        assertFalse(text.contains("薄弱点"))
    }

    @Test
    fun `single exclusion removes that reference only and missing data yields guidance`() {
        val bundle = RoleContextBundle(
            scope = ContextScope.PRIMARY,
            enabledCapabilities = setOf(CapabilityIds.COMPANION_IMPORTANT_EVENTS, CapabilityIds.LIFE_PLAN),
            shareableEvents = listOf(event("e1", "要保留的事件"), event("e2", "这轮移除的事件")),
            activePlan = plan,
            excludedIds = setOf("e2"),
        )
        val text = RoleContextBuilder.composeBundle(bundle, todayStart)
        assertTrue(text.contains("要保留的事件"))
        assertFalse(text.contains("这轮移除的事件"))

        val empty = RoleContextBundle(
            scope = ContextScope.PRIMARY,
            enabledCapabilities = setOf(CapabilityIds.STUDY_PROGRESS, CapabilityIds.LIFE_TODO),
        )
        // 没有记录时不会编造资料（返回空串，由能力提示或界面引导下一步）。
        assertEquals("", RoleContextBuilder.composeBundle(empty, todayStart))
    }

    @Test
    fun `focus on weak topic appends related wrong question details only when focused`() {
        val attempts = listOf(attempt("a1", "时态", false), attempt("a2", "时态", true), attempt("a3", "几何", false))
        val normal = RoleContextBuilder.studyPrompt(attempts)
        assertFalse(normal.contains("本轮相关错题"))
        val focused = RoleContextBuilder.studyPrompt(attempts, RoleFocus(FocusType.WEAK_STUDY, "时态"))
        assertTrue(focused.contains("本轮相关错题/记录"))
        assertTrue(focused.contains("时态 题目"))
        assertTrue(focused.contains("解析内容"))
        assertFalse(focused.contains("几何 题目"))
    }

    @Test
    fun `updated outcome and revisit status feed future prompts correctly`() {
        val resolved = event("e1", "面试", followUp = EventFollowUp.DONE, outcome = "通过了")
        val revisit = event("e2", "面试二面", followUp = EventFollowUp.REVISIT)
        val prompt = RoleContextBuilder.shareableEventsPrompt(listOf(resolved, revisit), todayStart)
        assertTrue(prompt.contains("面试（"))
        assertTrue(prompt.contains("已解决"))
        assertTrue(prompt.contains("结果：通过了"))
        // 已解决的不再提示“尚未确认结果”。
        assertFalse(prompt.contains("面试（昨天，已解决，结果：通过了）：详情（尚未确认结果"))
        assertTrue(prompt.contains("面试二面"))
        assertFalse(prompt.contains("面试二面（昨天，稍后再聊）：详情（尚未确认结果"))
    }

    @Test
    fun `focus parsing round trips and rejects invalid`() {
        val focus = RoleFocus(FocusType.WEAK_STUDY, "时态 语法")
        assertEquals(focus, RoleFocus.parse(RoleFocus.encode(focus)))
        assertEquals(RoleFocus(FocusType.PLAN), RoleFocus.parse("PLAN"))
        assertEquals(null, RoleFocus.parse("BOGUS"))
        assertEquals(null, RoleFocus.parse(""))
    }
}
