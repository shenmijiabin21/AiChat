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
    fun `planned capability titles are reported separately from available ones`() {
        val tutor = RoleTemplateRegistry.find("tutor")!!
        val planned = RoleTemplateRegistry.plannedTitles(tutor)
        assertTrue(planned.contains("知识讲解"))
        assertFalse(planned.contains("随堂练习"))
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
    fun `effective set always includes always enabled and drops unknown or planned ids`() {
        val effective = RoleCapabilityPolicy.effective(
            setOf(CapabilityIds.STUDY_QUIZ, CapabilityIds.LIFE_TODO, "unknown.x", "companion.mood_journal")
        )
        assertTrue(effective.contains(CapabilityIds.CORE_CHAT))
        assertTrue(effective.contains(CapabilityIds.STUDY_QUIZ))
        assertFalse(effective.contains("unknown.x"))
        // 规划中能力即使被写入启用状态也视为未启用，不会触发任何调用。
        assertFalse(effective.contains(CapabilityIds.LIFE_TODO))
        assertFalse(RoleCapabilityPolicy.canUse(effective, CapabilityIds.LIFE_TODO))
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
    fun `template defaults only include available capabilities`() {
        val tutorDefaults = RoleCapabilityRegistry.defaultEnabledForTemplate("tutor")
        assertTrue(tutorDefaults.contains(CapabilityIds.STUDY_QUIZ))
        assertTrue(tutorDefaults.contains(CapabilityIds.CORE_CHAT))
        assertFalse(tutorDefaults.contains(CapabilityIds.STUDY_EXPLAIN))
        // 贴心朋友：首批能力都规划中，只有基础聊天 + 记忆默认启用，不会开启规划能力。
        val companionDefaults = RoleCapabilityRegistry.defaultEnabledForTemplate("companion")
        assertEquals(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.CORE_MEMORY), companionDefaults)
    }

    @Test
    fun `card types follow enabled capabilities`() {
        val none = RoleCapabilityPolicy.allowedCardTypes(RoleCapabilityPolicy.legacyEnabled())
        assertFalse(none.contains(CardProtocol.TYPE_QUIZ_CHOICE))
        val withQuiz = RoleCapabilityPolicy.allowedCardTypes(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ))
        assertTrue(withQuiz.contains(CardProtocol.TYPE_QUIZ_CHOICE))
        val spec = RoleCapabilityRegistry.specForCardType(CardProtocol.TYPE_QUIZ_CHOICE)
        assertEquals(CapabilityIds.STUDY_QUIZ, spec?.id)
        assertNull(RoleCapabilityRegistry.specForCardType("unknown_type"))
    }

    @Test
    fun `capability prompt only mentions enabled quiz capability`() {
        val legacyPrompt = CapabilityPrompt.build(RoleCapabilityPolicy.legacyEnabled())
        assertFalse(legacyPrompt.contains("quiz_choice"))
        val quizPrompt = CapabilityPrompt.build(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ))
        assertTrue(quizPrompt.contains("quiz_choice"))
        assertTrue(quizPrompt.contains(CardProtocol.FENCE_LABEL))
        // 规划中的能力不会生成任何提示文本。
        val plannedOnly = CapabilityPrompt.build(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.LIFE_TODO))
        assertTrue(plannedOnly.isBlank())
    }

    @Test
    fun `quick actions only list implemented enabled capabilities`() {
        assertTrue(RoleQuickActions.forEnabled(RoleCapabilityPolicy.legacyEnabled()).isEmpty())
        val actions = RoleQuickActions.forEnabled(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ))
        assertEquals(listOf(CapabilityIds.STUDY_QUIZ), actions.map { it.capabilityId })
        assertTrue(RoleQuickActions.forEnabled(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.LIFE_TODO)).isEmpty())
    }
}
