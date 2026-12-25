package com.aichat.app.domain.role

import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.TutorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class StudyAndReminderLogicTest {

    private fun attempt(
        id: String,
        topic: String,
        correct: Boolean?,
        at: Long,
        type: String = "SINGLE",
        source: String = "LOCAL",
    ) = StudyAttempt(
        id = id, ownerFriendId = "f1", topicId = null, topicTitle = topic,
        questionType = type, question = "q", userAnswer = "a", correct = correct,
        evaluationSource = source, createdAt = at,
    )

    @Test
    fun `study stats computes transparent accuracy per topic and marks weak topics`() {
        val overview = StudyStats.overview(
            listOf(
                attempt("a1", "分数", true, 1),
                attempt("a2", "分数", false, 2),
                attempt("a3", "分数", false, 3),
                attempt("a4", "几何", true, 4),
                attempt("a5", "几何", true, 5),
                attempt("a6", "函数", null, 6, type = "SHORT"),
            )
        )
        assertEquals(6, overview.totalAttempts)
        assertEquals(5, overview.judgedAttempts)
        assertEquals(3, overview.correctAttempts)
        assertEquals(0.6f, overview.accuracy!!, 0.001f)
        val fraction = overview.topics.first { it.topicTitle == "分数" }
        assertEquals(3, fraction.attempts)
        assertEquals(1, fraction.correct)
        assertTrue(fraction.needsReview)
        val geometry = overview.topics.first { it.topicTitle == "几何" }
        assertFalse(geometry.needsReview)
        // 未判定的简答题计入次数但不计入正确率分母，也不会被当作错题。
        val fn = overview.topics.first { it.topicTitle == "函数" }
        assertEquals(1, fn.attempts)
        assertEquals(0, fn.judged)
        assertNull(fn.accuracy)
        assertFalse(fn.needsReview)
        assertEquals(listOf("分数"), overview.weakTopics)
        // 薄弱主题排在前面。
        assertEquals("分数", overview.topics.first().topicTitle)
    }

    @Test
    fun `study stats never fabricates accuracy for empty data`() {
        val overview = StudyStats.overview(emptyList())
        assertNull(overview.accuracy)
        assertEquals(0, overview.totalAttempts)
        assertTrue(overview.topics.isEmpty())
        assertTrue(overview.weakTopics.isEmpty())
    }

    @Test
    fun `reminder time rejects past and malformed input`() {
        val zone = TimeZone.getTimeZone("Asia/Shanghai")
        val now = ReminderTime.parseLocal("2026-12-25 10:00", zone)!!
        val ok = ReminderTime.parseUserTime("2026-12-25 11:00", now, zone)
        assertTrue(ok is ParsedTime.Ok)
        assertEquals(ReminderTime.parseLocal("2026-12-25 11:00", zone)!!, (ok as ParsedTime.Ok).at)
        assertTrue(ReminderTime.parseUserTime("2026-12-25 09:00", now, zone) is ParsedTime.Error)
        assertTrue(ReminderTime.parseUserTime("tomorrow", now, zone) is ParsedTime.Error)
        assertTrue(ReminderTime.parseUserTime("", now, zone) is ParsedTime.Error)
    }

    @Test
    fun `valid future returns null for null or past`() {
        assertNull(ReminderTime.validFuture(null, 100))
        assertNull(ReminderTime.validFuture(100, 100))
        assertNull(ReminderTime.validFuture(50, 100))
        assertEquals(101L, ReminderTime.validFuture(101, 100))
    }

    @Test
    fun `start of day respects given timezone`() {
        val zone = TimeZone.getTimeZone("Asia/Shanghai")
        val afternoon = ReminderTime.parseLocal("2026-12-25 15:30", zone)!!
        val start = ReminderTime.startOfDay(afternoon, zone)
        assertEquals(ReminderTime.parseLocal("2026-12-25 00:00", zone)!!, start)
    }

    @Test
    fun `role config codec round trips tutor config and greeting prompts`() {
        val config = TutorConfig.normalize(
            TutorConfig(subject = " 数学 ", difficulty = "进阶", heuristic = false, quizCount = 9, preferQuestionsOverAnswers = false, language = "zh")
        )
        assertEquals(TutorConfig.MIN_QUIZ_COUNT, TutorConfig.MIN_QUIZ_COUNT)
        val normalized = TutorConfig.normalize(config)
        assertEquals("数学", normalized.subject)
        assertEquals(TutorConfig.MAX_QUIZ_COUNT, normalized.quizCount)
        val json = RoleConfigCodec.encodeTutor(normalized)
        val decoded = RoleConfigCodec.decodeTutor(json)!!
        assertEquals("数学", decoded.subject)
        assertEquals("进阶", decoded.difficulty)
        assertFalse(decoded.heuristic)
        assertFalse(decoded.preferQuestionsOverAnswers)
        assertEquals(TutorConfig.MAX_QUIZ_COUNT, decoded.quizCount)
        assertEquals("zh", decoded.language)
        assertNull(RoleConfigCodec.decodeTutor("bad json"))
        assertNull(RoleConfigCodec.decodeTutor(null))

        val greeting = RoleConfigCodec.encodeGreeting(com.aichat.app.domain.model.GreetingPrompts(listOf("嗨", "在吗", "嗨", "")))
        val prompts = RoleConfigCodec.decodeGreeting(greeting).prompts
        assertEquals(listOf("嗨", "在吗"), prompts)
        assertTrue(RoleConfigCodec.decodeGreeting(null).prompts.isEmpty())
    }

    @Test
    fun `tutor config normalizes invalid difficulty`() {
        val normalized = TutorConfig.normalize(TutorConfig(difficulty = "超越宇宙", quizCount = 0))
        assertEquals("适中", normalized.difficulty)
        assertEquals(TutorConfig.MIN_QUIZ_COUNT, normalized.quizCount)
    }

    @Test
    fun `role context only includes tutor config and shareable events when enabled and allowed`() {
        val config = TutorConfig(subject = "数学", heuristic = true, preferQuestionsOverAnswers = true, quizCount = 3)
        val events = listOf(
            ImportantEvent(id = "e1", ownerFriendId = "f1", title = "生日", detail = "12月25日", shareable = true, createdAt = 1, updatedAt = 1),
            ImportantEvent(id = "e2", ownerFriendId = "f1", title = "秘密", detail = "不要外发", shareable = false, createdAt = 2, updatedAt = 2),
        )
        val enabled = setOf(CapabilityIds.STUDY_EXPLAIN, CapabilityIds.COMPANION_IMPORTANT_EVENTS)
        val text = RoleContextBuilder.compose(enabled, config, events)
        assertTrue(text.contains("科目：数学"))
        assertTrue(text.contains("生日"))
        // 未标记 shareable 的事件不会被组装进上下文。
        assertFalse(text.contains("秘密"))

        // 能力关闭时既不带老师配置也不带事件。
        val disabled = RoleContextBuilder.compose(RoleCapabilityPolicy.legacyEnabled(), config, events)
        assertTrue(disabled.isBlank())

        // 仅启用事件能力时不带老师配置。
        val onlyEvents = RoleContextBuilder.compose(setOf(CapabilityIds.COMPANION_IMPORTANT_EVENTS), config, events)
        assertFalse(onlyEvents.contains("科目：数学"))
        assertTrue(onlyEvents.contains("生日"))
    }

    @Test
    fun `shareable events prompt is empty when no events`() {
        assertTrue(RoleContextBuilder.shareableEventsPrompt(emptyList()).isBlank())
        assertNotNull(RoleContextBuilder.shareableEventsPrompt(emptyList()))
    }
}
