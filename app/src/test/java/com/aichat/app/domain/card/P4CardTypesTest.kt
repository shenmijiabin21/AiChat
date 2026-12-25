package com.aichat.app.domain.card

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P4CardTypesTest {

    private val allTypes = setOf(
        CardProtocol.TYPE_QUIZ_CHOICE,
        CardProtocol.TYPE_QUIZ_MULTI_CHOICE,
        CardProtocol.TYPE_QUIZ_SHORT_ANSWER,
        CardProtocol.TYPE_MOOD_CHECKIN,
        CardProtocol.TYPE_EVENT_NOTE,
        CardProtocol.TYPE_TODO_PROPOSAL,
        CardProtocol.TYPE_REMINDER_PROPOSAL,
    )

    private fun fence(body: String) = "```aichat-card\n$body\n```"

    @Test
    fun `extracts multi choice quiz and validates answer indices`() {
        val body = """{"schemaVersion":1,"type":"quiz_multi_choice","payload":{"question":"哪些是偶数？","options":["2","3","4","5"],"correctIndices":[2,0],"explanation":"2和4","topic":"数学"}}"""
        val result = CardParser.extract("正文\n${fence(body)}", allTypes)
        assertEquals("正文", result.cleanText)
        val card = result.card!!
        assertEquals(CardProtocol.TYPE_QUIZ_MULTI_CHOICE, card.type)
        // 重复/乱序的索引被规范化为去重升序。
        assertEquals(listOf(0, 2), card.quizMulti!!.correctIndices)

        val bad = CardParser.extract(fence(body.replace("[2,0]", "[]")), allTypes)
        assertNull(bad.card)
        val outOfRange = CardParser.extract(fence(body.replace("[2,0]", "[0,9]")), allTypes)
        assertNull(outOfRange.card)
    }

    @Test
    fun `multi choice grading requires exact set and is order independent`() {
        val payload = QuizMultiChoicePayload("q", listOf("a", "b", "c", "d"), correctIndices = listOf(2, 0))
        val ok = QuizGrader.gradeMulti(payload, listOf(0, 2), now = 1)
        assertTrue(ok.correct)
        assertEquals(listOf(0, 2), ok.selectedIndices)
        val missing = QuizGrader.gradeMulti(payload, listOf(0), now = 1)
        assertFalse(missing.correct)
        val extra = QuizGrader.gradeMulti(payload, listOf(0, 2, 3), now = 1)
        assertFalse(extra.correct)
    }

    @Test
    fun `extracts short answer card with optional reference answer`() {
        val body = """{"schemaVersion":1,"type":"quiz_short_answer","payload":{"question":"解释什么是光合作用","referenceAnswer":"植物利用光能合成有机物","explanation":"","topic":"生物"}}"""
        val result = CardParser.extract(fence(body), allTypes)
        val card = result.card!!
        assertEquals(CardProtocol.TYPE_QUIZ_SHORT_ANSWER, card.type)
        assertEquals("植物利用光能合成有机物", card.quizShort!!.referenceAnswer)
        val emptyQuestion = CardParser.extract(fence("""{"type":"quiz_short_answer","payload":{"question":"","referenceAnswer":"x"}}"""), allTypes)
        assertNull(emptyQuestion.card)
    }

    @Test
    fun `short answer graded short stays unjudged until evaluated`() {
        val result = QuizGrader.gradeShort(" 我的答案 ", now = 5)
        assertEquals("我的答案", result.answer)
        assertNull(result.evaluatedCorrect)
        assertEquals("LOCAL", result.evaluationSource)
    }

    @Test
    fun `extracts mood checkin with defaults and custom options`() {
        val defaults = CardParser.extract(fence("""{"schemaVersion":1,"type":"mood_checkin","payload":{}}"""), allTypes)
        val card = defaults.card!!
        assertEquals(CardProtocol.TYPE_MOOD_CHECKIN, card.type)
        assertEquals(4, card.mood!!.options.size)
        assertTrue(card.mood!!.allowNote)

        val custom = CardParser.extract(fence("""{"schemaVersion":1,"type":"mood_checkin","payload":{"prompt":"现在感觉如何？","options":["很好","一般"],"allowNote":false}}"""), allTypes)
        assertEquals(listOf("很好", "一般"), custom.card!!.mood!!.options)
        assertFalse(custom.card!!.mood!!.allowNote)

        val tooMany = (1..9).joinToString(",") { "\"m$it\"" }
        assertNull(CardParser.extract(fence("""{"type":"mood_checkin","payload":{"options":[$tooMany]}}"""), allTypes).card)
    }

    @Test
    fun `extracts event note and defaults shareable to false`() {
        val card = CardParser.extract(fence("""{"schemaVersion":1,"type":"event_note","payload":{"title":"初次见面","detail":"2026年春天"}}"""), allTypes).card!!
        assertEquals("初次见面", card.event!!.title)
        assertFalse(card.event!!.shareable)
        val badTitle = CardParser.extract(fence("""{"type":"event_note","payload":{"title":"","detail":"x"}}"""), allTypes)
        assertNull(badTitle.card)
    }

    @Test
    fun `extracts todo proposal with priority clamped and null due date`() {
        val card = CardParser.extract(fence("""{"schemaVersion":1,"type":"todo_proposal","payload":{"title":"整理资料","notes":"周五前","suggestedDueAt":null,"priority":9}}"""), allTypes).card!!
        assertEquals("整理资料", card.todo!!.title)
        assertEquals(3, card.todo!!.priority)
        assertNull(card.todo!!.suggestedDueAt)
        val missingTitle = CardParser.extract(fence("""{"type":"todo_proposal","payload":{"title":"  "}}"""), allTypes)
        assertNull(missingTitle.card)
    }

    @Test
    fun `reminder proposal only claims confirmed time when explicitly provided`() {
        val unconfirmed = CardParser.extract(
            fence("""{"schemaVersion":1,"type":"reminder_proposal","payload":{"title":"喝水","suggestedAt":1700000000000}}"""),
            allTypes,
        ).card!!
        // 未显式 timeConfirmed 时，不把模型猜测的时间当成已确认。
        assertFalse(unconfirmed.reminder!!.timeConfirmed)
        assertEquals(1700000000000L, unconfirmed.reminder!!.suggestedAt)

        val confirmed = CardParser.extract(
            fence("""{"schemaVersion":1,"type":"reminder_proposal","payload":{"title":"开会","suggestedAt":1700000000000,"timeConfirmed":true}}"""),
            allTypes,
        ).card!!
        assertTrue(confirmed.reminder!!.timeConfirmed)

        val noTime = CardParser.extract(fence("""{"type":"reminder_proposal","payload":{"title":"待定","timeConfirmed":true}}"""), allTypes).card!!
        assertNull(noTime.reminder!!.suggestedAt)
        assertFalse(noTime.reminder!!.timeConfirmed)
    }

    @Test
    fun `unknown card types remain rejected and degrade to text`() {
        val body = """{"schemaVersion":1,"type":"delete_everything","payload":{"x":1}}"""
        val result = CardParser.extract("正文\n${fence(body)}", allTypes)
        assertEquals("正文", result.cleanText)
        assertNull(result.card)
        assertTrue(result.error!!.contains("未启用"))
    }

    @Test
    fun `card type allowed only when its capability enabled`() {
        val body = fence("""{"schemaVersion":1,"type":"todo_proposal","payload":{"title":"x"}}""")
        // 未启用 life.todo 时，即使在其他能力允许集合内也不识别 todo 卡片。
        val allowedOnlyQuiz = setOf(CardProtocol.TYPE_QUIZ_CHOICE)
        assertNull(CardParser.extract(body, allowedOnlyQuiz).card)
        assertNotNull(CardParser.extract(body, allTypes).card)
    }
}
