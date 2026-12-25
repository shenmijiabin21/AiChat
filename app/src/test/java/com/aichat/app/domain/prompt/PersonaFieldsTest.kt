package com.aichat.app.domain.prompt

import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaFieldsTest {

    private fun friend(
        systemPrompt: String = "",
        callUser: String? = null,
        callSelf: String? = null,
        speakingStyle: String? = null,
        replyLength: String? = null,
        backgroundStory: String? = null,
    ) = Friend(
        id = "f1", name = "小艾", avatar = "🙂", signature = "", status = "online",
        systemPrompt = systemPrompt, greeting = "", createdAt = 0, updatedAt = 0,
        callUser = callUser, callSelf = callSelf, speakingStyle = speakingStyle,
        replyLength = replyLength, backgroundStory = backgroundStory,
    )

    @Test
    fun `compose joins provided fields with labels`() {
        val text = PersonaFields.compose(
            friend(
                callSelf = "小艾",
                callUser = "主人",
                speakingStyle = "温柔简洁",
                replyLength = "简洁（1-3 句）",
                backgroundStory = "住在森林里的精灵",
            )
        )
        assertTrue(text.contains("【称呼】你自称「小艾」。你称呼用户为「主人」。"))
        assertTrue(text.contains("【交流风格】温柔简洁"))
        assertTrue(text.contains("【回复长度】简洁（1-3 句）"))
        assertTrue(text.contains("【角色背景】住在森林里的精灵"))
    }

    @Test
    fun `empty fields produce empty persona`() {
        assertEquals("", PersonaFields.compose(friend()))
    }

    @Test
    fun `system prompt combines persona and advanced prompt`() {
        val prompt = PromptBuilder.buildSystemPrompt(
            friendSystemPrompt = "你是{{char}}，服务{{user}}。",
            charName = "小艾",
            userName = "阿明",
            persona = PersonaFields.compose(friend(callUser = "阿明", speakingStyle = "温和")),
        )
        assertTrue(prompt.contains("【交流风格】温和"))
        assertTrue(prompt.contains("你是小艾，服务阿明。"))
        assertTrue(prompt.contains("用户昵称是「阿明」"))
    }

    @Test
    fun `prompt without persona and without system prompt still gets default`() {
        val prompt = PromptBuilder.buildSystemPrompt("", "小艾", persona = null)
        assertTrue(prompt.contains("AI 助手"))
        assertFalse(prompt.contains("【称呼】"))
    }
}
