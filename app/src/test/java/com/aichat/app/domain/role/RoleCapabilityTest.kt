package com.aichat.app.domain.role

import com.aichat.app.domain.card.CardProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleCapabilityTest {

    @Test
    fun `three first batch role templates exist with expected capabilities`() {
        val companion = RoleTemplateRegistry.find("companion")
        val tutor = RoleTemplateRegistry.find("tutor")
        val steward = RoleTemplateRegistry.find("steward")
        assertNotNull(companion)
        assertNotNull(tutor)
        assertNotNull(steward)
        assertTrue(companion!!.capabilities.contains(CapabilityIds.COMPANION_MOOD_JOURNAL))
        assertTrue(tutor!!.capabilities.contains(CapabilityIds.STUDY_QUIZ))
        assertTrue(steward!!.capabilities.contains(CapabilityIds.LIFE_TODO))
        assertNotNull(RoleTemplateRegistry.find("general"))
    }

    @Test
    fun `first batch templates no longer contain planned capabilities`() {
        val tutor = RoleTemplateRegistry.find("tutor")!!
        assertTrue(RoleTemplateRegistry.plannedTitles(tutor).isEmpty())
        val companion = RoleTemplateRegistry.find("companion")!!
        assertTrue(RoleTemplateRegistry.plannedTitles(companion).isEmpty())
    }

    @Test
    fun `legacy friends keep chat and memory only`() {
        val legacy = RoleCapabilityPolicy.legacyEnabled()
        assertEquals(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.CORE_MEMORY), legacy)
        assertTrue(RoleCapabilityPolicy.canUse(legacy, CapabilityIds.CORE_CHAT))
        assertTrue(RoleCapabilityPolicy.canUse(legacy, CapabilityIds.CORE_MEMORY))
        assertFalse(RoleCapabilityPolicy.canUse(legacy, CapabilityIds.STUDY_QUIZ))
        assertTrue(RoleCapabilityPolicy.canInjectMemories(legacy))
    }

    @Test
    fun `effective set always includes always enabled and drops unknown ids`() {
        val effective = RoleCapabilityPolicy.effective(
            setOf(CapabilityIds.STUDY_QUIZ, CapabilityIds.LIFE_TODO, "unknown.x", "companion.mood_journal")
        )
        assertTrue(effective.contains(CapabilityIds.CORE_CHAT))
        assertTrue(effective.contains(CapabilityIds.STUDY_QUIZ))
        assertTrue(effective.contains(CapabilityIds.LIFE_TODO))
        assertTrue(effective.contains(CapabilityIds.COMPANION_MOOD_JOURNAL))
        assertFalse(effective.contains("unknown.x"))
    }

    @Test
    fun `always enabled capability cannot be disabled`() {
        val effective = RoleCapabilityPolicy.effective(setOf(CapabilityIds.CORE_MEMORY))
        assertTrue(effective.contains(CapabilityIds.CORE_CHAT))
        assertTrue(effective.contains(CapabilityIds.CORE_MEMORY))
        assertTrue(RoleCapabilityPolicy.canInjectMemories(effective))
        // 关闭长期记忆：核心聊天仍在，仅不再注入记忆。
        val withoutMemory = RoleCapabilityPolicy.effective(setOf(CapabilityIds.STUDY_QUIZ))
        assertEquals(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ), withoutMemory)
        assertFalse(RoleCapabilityPolicy.canInjectMemories(withoutMemory))
    }

    @Test
    fun `planned capabilities are rejected by policy`() {
        val fakePlanned = CapabilitySpec(
            id = "future.thing",
            title = "未来能力",
            description = "",
            category = CapabilityCategory.CORE,
            status = CapabilityStatus.PLANNED,
        )
        assertEquals(CapabilityStatus.PLANNED, fakePlanned.status)
        assertFalse(RoleCapabilityPolicy.canUse(setOf("future.thing"), "future.thing"))
    }

    @Test
    fun `template defaults include available template capabilities`() {
        val tutorDefaults = RoleCapabilityRegistry.defaultEnabledForTemplate("tutor")
        assertTrue(tutorDefaults.contains(CapabilityIds.STUDY_QUIZ))
        assertTrue(tutorDefaults.contains(CapabilityIds.STUDY_EXPLAIN))
        assertTrue(tutorDefaults.contains(CapabilityIds.STUDY_PROGRESS))
        assertTrue(tutorDefaults.contains(CapabilityIds.CORE_CHAT))
        val companionDefaults = RoleCapabilityRegistry.defaultEnabledForTemplate("companion")
        assertTrue(companionDefaults.contains(CapabilityIds.COMPANION_MOOD_JOURNAL))
        assertTrue(companionDefaults.contains(CapabilityIds.COMPANION_IMPORTANT_EVENTS))
        assertTrue(companionDefaults.contains(CapabilityIds.COMPANION_GREETING))
        // 通用助手仍只有聊天 + 记忆。
        assertEquals(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.CORE_MEMORY), RoleCapabilityRegistry.defaultEnabledForTemplate("general"))
    }

    @Test
    fun `card types follow enabled capabilities`() {
        val none = RoleCapabilityPolicy.allowedCardTypes(RoleCapabilityPolicy.legacyEnabled())
        assertFalse(none.contains(CardProtocol.TYPE_QUIZ_CHOICE))
        val withQuiz = RoleCapabilityPolicy.allowedCardTypes(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ))
        assertTrue(withQuiz.contains(CardProtocol.TYPE_QUIZ_CHOICE))
        assertTrue(withQuiz.contains(CardProtocol.TYPE_QUIZ_MULTI_CHOICE))
        assertTrue(withQuiz.contains(CardProtocol.TYPE_QUIZ_SHORT_ANSWER))
        val spec = RoleCapabilityRegistry.specForCardType(CardProtocol.TYPE_QUIZ_CHOICE)
        assertEquals(CapabilityIds.STUDY_QUIZ, spec?.id)
        assertEquals(CapabilityIds.COMPANION_MOOD_JOURNAL, RoleCapabilityRegistry.specForCardType(CardProtocol.TYPE_MOOD_CHECKIN)?.id)
        assertEquals(CapabilityIds.COMPANION_IMPORTANT_EVENTS, RoleCapabilityRegistry.specForCardType(CardProtocol.TYPE_EVENT_NOTE)?.id)
        assertEquals(CapabilityIds.LIFE_TODO, RoleCapabilityRegistry.specForCardType(CardProtocol.TYPE_TODO_PROPOSAL)?.id)
        assertEquals(CapabilityIds.LIFE_REMINDER, RoleCapabilityRegistry.specForCardType(CardProtocol.TYPE_REMINDER_PROPOSAL)?.id)
        assertNull(RoleCapabilityRegistry.specForCardType("unknown_type"))
    }

    @Test
    fun `capability prompt only mentions enabled capabilities`() {
        val legacyPrompt = CapabilityPrompt.build(RoleCapabilityPolicy.legacyEnabled())
        assertFalse(legacyPrompt.contains("quiz_choice"))
        assertFalse(legacyPrompt.contains("mood_checkin"))
        val quizPrompt = CapabilityPrompt.build(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ))
        assertTrue(quizPrompt.contains("quiz_choice"))
        assertTrue(quizPrompt.contains("quiz_multi_choice"))
        assertTrue(quizPrompt.contains("quiz_short_answer"))
        assertTrue(quizPrompt.contains(CardProtocol.FENCE_LABEL))
        val companionPrompt = CapabilityPrompt.build(setOf(CapabilityIds.COMPANION_MOOD_JOURNAL, CapabilityIds.COMPANION_IMPORTANT_EVENTS))
        assertTrue(companionPrompt.contains("mood_checkin"))
        assertTrue(companionPrompt.contains("event_note"))
        val lifePrompt = CapabilityPrompt.build(setOf(CapabilityIds.LIFE_TODO, CapabilityIds.LIFE_REMINDER))
        assertTrue(lifePrompt.contains("todo_proposal"))
        assertTrue(lifePrompt.contains("reminder_proposal"))
        assertFalse(lifePrompt.contains("quiz_choice"))
    }

    @Test
    fun `quick actions only list enabled capabilities`() {
        assertTrue(RoleQuickActions.forEnabled(RoleCapabilityPolicy.legacyEnabled()).isEmpty())
        val actions = RoleQuickActions.forEnabled(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ))
        assertEquals(setOf(CapabilityIds.STUDY_QUIZ), actions.map { it.capabilityId }.toSet())
        val life = RoleQuickActions.forEnabled(setOf(CapabilityIds.LIFE_TODO, CapabilityIds.LIFE_REMINDER))
        assertTrue(life.any { it.capabilityId == CapabilityIds.LIFE_TODO })
        assertTrue(life.any { it.capabilityId == CapabilityIds.LIFE_REMINDER })
    }
}
