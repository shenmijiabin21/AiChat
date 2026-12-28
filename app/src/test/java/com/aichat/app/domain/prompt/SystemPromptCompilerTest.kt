package com.aichat.app.domain.prompt

import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.role.RoleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPromptCompilerTest {

    private fun section(kind: PromptSectionKind, text: String) = PromptSection(kind, text)

    @Test
    fun `fits everything when within budget and preserves order`() {
        val compiled = SystemPromptCompiler.compile(
            listOf(
                section(PromptSectionKind.IDENTITY, "身份"),
                section(PromptSectionKind.EXPRESSION, "表达"),
                section(PromptSectionKind.MEMORY, "记忆"),
            ),
            budgetTokens = 1000,
        )
        assertFalse(compiled.shortened)
        assertEquals("身份\n\n表达\n\n记忆", compiled.text)
        assertTrue(compiled.dropped.isEmpty())
    }

    @Test
    fun `drops lower priority sections first under tight budget`() {
        val longBackground = "背景".repeat(100)
        val compiled = SystemPromptCompiler.compile(
            listOf(
                section(PromptSectionKind.IDENTITY, "你是林晚。"),
                section(PromptSectionKind.EXPRESSION, "【称呼】你自称「晚晚」。"),
                section(PromptSectionKind.BACKGROUND, longBackground),
                section(PromptSectionKind.CAPABILITY_PROTOCOL, "【互动卡片】```json\n{...}\n```"),
            ),
            budgetTokens = 60,
        )
        assertTrue(compiled.shortened)
        assertTrue(compiled.text.contains("你是林晚"))
        // 身份与表达优先保留；背景与协议允许被省略。
        assertTrue(compiled.text.contains("晚晚"))
        assertTrue(compiled.dropped.any { it == PromptSectionKind.BACKGROUND || it == PromptSectionKind.CAPABILITY_PROTOCOL })
    }

    @Test
    fun `capability protocol is never half-truncated`() {
        val protocol = "【互动卡片】" + "x".repeat(400)
        val compiled = SystemPromptCompiler.compile(
            listOf(
                section(PromptSectionKind.IDENTITY, "身份"),
                section(PromptSectionKind.CAPABILITY_PROTOCOL, protocol),
            ),
            budgetTokens = 100,
        )
        assertFalse(compiled.text.contains("互动卡片"))
        assertTrue(compiled.dropped.contains(PromptSectionKind.CAPABILITY_PROTOCOL))
    }

    @Test
    fun `runtime facts outrank memory and summary`() {
        val compiled = SystemPromptCompiler.compile(
            listOf(
                section(PromptSectionKind.IDENTITY, "身份"),
                section(PromptSectionKind.MEMORY, "Memory ".repeat(40)),
                section(PromptSectionKind.SUMMARY, "Summary ".repeat(40)),
                section(PromptSectionKind.RUNTIME_FACTS, "【当前方案】日本七日自由行"),
            ),
            budgetTokens = 60,
        )
        assertTrue(compiled.text.contains("日本七日自由行"))
        assertTrue(compiled.dropped.contains(PromptSectionKind.SUMMARY) || compiled.dropped.contains(PromptSectionKind.MEMORY))
    }

    @Test
    fun `private context keeps identity and current question and trims long persona instead of dropping all`() {
        val longProfile = RoleProfile(
            occupation = "独立插画师",
            freeDescription = "林晚，25 岁，独立插画师。".repeat(200),
            worldRules = "画中的东西会在午夜活过来。".repeat(200),
            personalityTags = listOf("慢热", "爱吐槽"),
            situationalBehavior = "对生人慢热，熟悉后很活泼。",
        )
        val friend = Friend(
            id = "f1", name = "林晚", avatar = "🙂", signature = "", status = "online",
            systemPrompt = "", greeting = "", createdAt = 0, updatedAt = 0,
            callSelf = "晚晚", speakingStyle = "慢热、熟人面前爱吐槽", profile = longProfile,
        )
        val result = ContextBuilder.buildPrivate(
            friend = friend,
            history = (1..5).map {
                MessageEntity(
                    id = "m$it", threadId = "t1", senderType = if (it % 2 == 0) "USER" else "FRIEND",
                    senderFriendId = if (it % 2 == 1) "f1" else null, content = "历史".repeat(30),
                    status = "COMPLETE", createdAt = it.toLong(),
                )
            },
            userMessage = "今天好累",
            roleFactsPrompt = "【当前方案】日本七日自由行：预算 10000 元",
            capabilityPrompt = "【互动卡片：随堂练习】" + "quiz_choice ".repeat(100),
            budgetTokens = 400,
        )
        val system = result.messages.first().text
        assertTrue(system.contains("林晚"))
        assertTrue(system.contains("晚晚"))
        // 当前问题始终保留在末尾。
        assertEquals("今天好累", result.messages.last().text)
        // 超出预算时不会被静默全部截空：仍然有可用的身份信息。
        assertTrue(system.length > 20)
    }

    @Test
    fun `group prompt keeps at least some history and never exceeds budget via oversized system`() {
        val longPrompt = "设定".repeat(1500)
        val a = Friend(id = "f1", name = "小艾", avatar = "🙂", signature = "", status = "online", systemPrompt = longPrompt, greeting = "", createdAt = 0, updatedAt = 0)
        val b = Friend(id = "f2", name = "翻译官", avatar = "🙂", signature = "", status = "online", systemPrompt = "你是翻译官。", greeting = "", createdAt = 0, updatedAt = 0)
        val history = listOf(
            MessageEntity(id = "m1", threadId = "g1", senderType = "USER", senderFriendId = null, content = "你们好", status = "COMPLETE", createdAt = 1),
        )
        val result = GroupPromptBuilder.buildForMember(speaker = a, members = listOf(a, b), history = history, userName = "阿明", budgetTokens = 200)
        val system = result.messages.first().text
        assertTrue(TokenEstimator.estimate(system) <= 200)
        assertTrue(result.messages.any { it.text.contains("你们好") || it.text.contains("阿明") })
        assertEquals("轮到你了，请以「小艾」的身份发言。", result.messages.last().text)
    }
}
