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

    @Test
    fun `profile round trips through config with schema version 3`() {
        val profile = com.aichat.app.domain.role.RoleProfile(
            occupation = "插画师",
            worldEra = "近未来",
            personalityTags = listOf("慢热", "爱吐槽"),
            personalityTraits = mapOf("social" to -1, "humor" to 2),
            initialRelationship = "旅行中认识的朋友",
            relationshipMode = com.aichat.app.domain.role.RoleProfile.RELATIONSHIP_DYNAMIC,
        )
        val withProfile = FriendConfigExport.fromEntity(entity).copy(profile = profile)
        val json = FriendConfigCodec.encode(withProfile)
        assert(json.contains("\"schemaVersion\": 4"))
        assert(!json.contains("apiKey", ignoreCase = true))
        val decoded = FriendConfigCodec.decode(json)
        assertNotNull(decoded)
        assertEquals(profile, decoded!!.profile)
    }

    @Test
    fun `role model ref round trips without bundling assets`() {
        val withModel = FriendConfigExport.fromEntity(entity).copy(roleModelRef = "role_models/a.vrm")
        val json = FriendConfigCodec.encode(withModel)
        val decoded = FriendConfigCodec.decode(json)
        assertNotNull(decoded)
        assertEquals("role_models/a.vrm", decoded!!.roleModelRef)
        assert(!json.contains("installed"))
    }

    @Test
    fun `config schema version 5 is rejected as too new`() {
        val raw = """{"schemaVersion":5,"name":"未来好友"}"""
        assertNull(FriendConfigCodec.decode(raw))
    }
}
