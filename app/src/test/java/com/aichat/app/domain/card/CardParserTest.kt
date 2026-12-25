package com.aichat.app.domain.card

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardParserTest {

    private val quizAllowed = setOf(CardProtocol.TYPE_QUIZ_CHOICE)

    private fun quizJson(
        question: String = "1+1=?",
        options: List<String> = listOf("1", "2", "3"),
        correctIndex: Int = 1,
        explanation: String = "一加一等于二",
        topic: String = "算术",
        schemaVersion: Int = 1,
        type: String = CardProtocol.TYPE_QUIZ_CHOICE,
    ): String {
        val obj = buildJsonObject {
            put("schemaVersion", schemaVersion)
            put("type", type)
            putJsonObject("payload") {
                put("question", question)
                putJsonArray("options") { options.forEach { add(JsonPrimitive(it)) } }
                put("correctIndex", correctIndex)
                put("explanation", explanation)
                put("topic", topic)
            }
        }
        return obj.toString()
    }

    private fun fence(body: String, label: String = CardProtocol.FENCE_LABEL) =
        "```$label\n$body\n```"

    @Test
    fun `extracts valid quiz card and removes its block from text`() {
        val raw = "先想一想哦～\n${fence(quizJson())}\n"
        val result = CardParser.extract(raw, quizAllowed)
        assertEquals("先想一想哦～", result.cleanText)
        assertNull(result.error)
        val card = result.card
        assertNotNull(card)
        assertEquals(CardProtocol.TYPE_QUIZ_CHOICE, card!!.type)
        assertEquals(1, card.quiz!!.correctIndex)
        assertEquals(listOf("1", "2", "3"), card.quiz!!.options)
        assertEquals("一加一等于二", card.quiz!!.explanation)
    }

    @Test
    fun `plain text without fence is untouched`() {
        val raw = "这是一段普通回复。\n```json\n{\"a\":1}\n```"
        val result = CardParser.extract(raw, quizAllowed)
        assertEquals(raw, result.cleanText)
        assertNull(result.card)
        assertNull(result.error)
    }

    @Test
    fun `unclosed card fence degrades to text and strips trailing block`() {
        val raw = "开头正文\n```aichat-card\n{\"type\":\"quiz_choice\""
        val result = CardParser.extract(raw, quizAllowed)
        assertEquals("开头正文", result.cleanText)
        assertNull(result.card)
        assertTrue(result.error!!.contains("未完整闭合"))
    }

    @Test
    fun `malformed json card degrades without crashing`() {
        val raw = "看题：\n${fence("{not json")}"
        val result = CardParser.extract(raw, quizAllowed)
        assertEquals("看题：", result.cleanText)
        assertNull(result.card)
        assertTrue(result.error!!.contains("无法解析"))
    }

    @Test
    fun `disabled card type is rejected`() {
        val raw = fence(quizJson())
        val result = CardParser.extract(raw, allowedTypes = emptySet())
        assertNull(result.card)
        assertTrue(result.error!!.contains("未启用"))
    }

    @Test
    fun `too new schema version is rejected`() {
        val result = CardParser.extract(fence(quizJson(schemaVersion = 99)), quizAllowed)
        assertNull(result.card)
        assertTrue(result.error!!.contains("版本过新"))
    }

    @Test
    fun `multiple card blocks beyond limit are rejected`() {
        val raw = fence(quizJson()) + "\n" + fence(quizJson())
        val result = CardParser.extract(raw, quizAllowed)
        assertNull(result.card)
        assertTrue(result.error!!.contains("最多"))
    }

    @Test
    fun `correct index out of range is rejected`() {
        val result = CardParser.extract(fence(quizJson(correctIndex = 3)), quizAllowed)
        assertNull(result.card)
        assertTrue(result.error!!.contains("超出"))
    }

    @Test
    fun `too few or duplicate-style invalid options rejected`() {
        val tooFew = CardParser.extract(fence(quizJson(options = listOf("only"))), quizAllowed)
        assertNull(tooFew.card)
        val blankOption = CardParser.extract(fence(quizJson(options = listOf("a", " "))), quizAllowed)
        assertNull(blankOption.card)
    }

    @Test
    fun `oversized question is rejected`() {
        val result = CardParser.extract(fence(quizJson(question = "题".repeat(CardProtocol.MAX_QUESTION_CHARS + 1))), quizAllowed)
        assertNull(result.card)
        assertTrue(result.error!!.contains("过长"))
    }

    @Test
    fun `extra fields are dropped and payload normalized to whitelist`() {
        val obj = buildJsonObject {
            put("schemaVersion", 1)
            put("type", CardProtocol.TYPE_QUIZ_CHOICE)
            put("evil", "drop me")
            putJsonObject("payload") {
                put("question", "q")
                putJsonArray("options") { listOf("a", "b").forEach { add(JsonPrimitive(it)) } }
                put("correctIndex", 0)
                put("ownerFriendId", "other-friend")
                put("action", "delete_everything")
            }
        }
        val result = CardParser.extract(fence(obj.toString()), quizAllowed)
        assertNotNull(result.card)
        val payloadJson = result.card!!.payloadJson
        assertFalse(payloadJson.contains("ownerFriendId"))
        assertFalse(payloadJson.contains("delete_everything"))
        assertTrue(payloadJson.contains("\"question\":\"q\""))
    }

    @Test
    fun `quiz grader grades locally`() {
        val payload = QuizChoicePayload("q", listOf("a", "b", "c"), correctIndex = 1)
        val correct = QuizGrader.grade(payload, 1, now = 100)
        assertTrue(correct.correct)
        assertEquals("LOCAL", correct.evaluationSource)
        val wrong = QuizGrader.grade(payload, 0, now = 100)
        assertFalse(wrong.correct)
        assertEquals(1, wrong.correctIndex)
        assertEquals(0, wrong.selectedIndex)
    }

    @Test
    fun `stripBlocks removes card blocks for streaming preview`() {
        val raw = "思考中\n${fence(quizJson())}\n后续"
        assertFalse(CardParser.stripBlocks(raw).contains(CardProtocol.FENCE_LABEL))
        assertEquals("思考中", CardParser.stripBlocks("思考中\n```aichat-card\n{\"x\":1").trim())
    }

    @Test
    fun `payload encodes and decodes round trip`() {
        val payload = QuizChoicePayload("2*3=?", listOf("5", "6"), correctIndex = 1, explanation = "二三得六", topic = "乘法")
        val json = CardCodec.encodeQuizPayload(payload)
        assertEquals(payload, CardCodec.decodeQuizPayload(json))
        val result = QuizGrader.grade(payload, 1, 5)
        val resultJson = CardCodec.encodeQuizResult(result)
        assertEquals(result, CardCodec.decodeQuizResult(resultJson))
        assertNull(CardCodec.decodeQuizPayload("bad"))
        assertNull(CardCodec.decodeQuizResult(null))
    }
}
