package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FriendConfigCodecTest {

    private val entity = FriendEntity(
        id = "f1", name = "小艾", avatar = "🤖", signature = "温柔助手", status = "online",
        systemPrompt = "你是小艾。", greeting = "你好呀", temperature = 0.7f, topP = 0.9f,
        maxTokens = 1024, providerId = "p1", model = "m1", isBuiltin = true,
        createdAt = 1, updatedAt = 2,
        callUser = "主人", callSelf = "小艾", speakingStyle = "温柔", replyLength = "简洁（1-3 句）",
        backgroundStory = "森林精灵",
    )

    @Test
    fun `export includes persona fields but not api key or provider secret`() {
        val json = FriendConfigCodec.encode(FriendConfigExport.fromEntity(entity))
        assertEquals("小艾", FriendConfigExport.fromEntity(entity).callSelf)
        // 导出不含 provider 绑定（换设备无该渠道时仍可导入）、不含 Key 字段。
        assert(!json.contains("apiKey", ignoreCase = true))
        assert(json.contains("森林精灵"))
    }

    @Test
    fun `decode round trips all fields`() {
        val json = FriendConfigCodec.encode(FriendConfigExport.fromEntity(entity))
        val decoded = FriendConfigCodec.decode(json)
        assertNotNull(decoded)
        assertEquals("小艾", decoded!!.name)
        assertEquals("你是小艾。", decoded.systemPrompt)
        assertEquals("你好呀", decoded.greeting)
        assertEquals(0.7f, decoded.temperature)
        assertEquals("主人", decoded.callUser)
        assertEquals("简洁（1-3 句）", decoded.replyLength)
        assertEquals("森林精灵", decoded.backgroundStory)
    }

    @Test
    fun `decode rejects malformed or nameless config`() {
        assertNull(FriendConfigCodec.decode("not json"))
        assertNull(FriendConfigCodec.decode("""{"schemaVersion":1}"""))
        assertNull(FriendConfigCodec.decode("""{"schemaVersion":99,"name":"x"}"""))
    }

    @Test
    fun `capabilities and template id round trip without private data`() {
        val withCapabilities = FriendConfigExport.fromEntity(entity).copy(
            templateId = "tutor",
            capabilities = listOf("core.chat", "study.quiz"),
        )
        val json = FriendConfigCodec.encode(withCapabilities)
        val decoded = FriendConfigCodec.decode(json)
        assertNotNull(decoded)
        assertEquals("tutor", decoded!!.templateId)
        assertEquals(listOf("core.chat", "study.quiz"), decoded.capabilities)
        // 配置包不含私密业务数据字段。
        assert(!json.contains("moodEntry", ignoreCase = true))
        assert(!json.contains("todoItem", ignoreCase = true))
        assert(!json.contains("studyAttempt", ignoreCase = true))
    }

    @Test
    fun `legacy config without capabilities decodes with null capabilities`() {
        val legacy = """{"schemaVersion":1,"name":"旧好友","systemPrompt":"你好"}"""
        val decoded = FriendConfigCodec.decode(legacy)
        assertNotNull(decoded)
        assertNull(decoded!!.capabilities)
        assertNull(decoded.templateId)
    }
}
