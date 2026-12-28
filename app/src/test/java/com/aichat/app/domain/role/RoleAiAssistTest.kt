package com.aichat.app.domain.role

import com.aichat.app.domain.model.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleAiAssistTest {

    private val base = RoleDraftData(
        name = "林晚",
        signature = "慢热插画师",
        speakingStyle = "熟人面前爱吐槽",
        profile = RoleProfile(freeDescription = "25 岁独立插画师，养了一只猫，最近在准备画展"),
    )

    @Test
    fun `build messages includes scope instruction and only filled draft fields`() {
        val messages = RoleAiAssist.buildMessages(base, RoleAiScope.FILL_BLANK, userName = "阿明")
        assertEquals(2, messages.size)
        assertEquals(ChatRole.SYSTEM, messages[0].role)
        assertTrue(messages[0].text.contains("只补空缺"))
        assertTrue(messages[0].text.contains("personalityTraits"))
        assertTrue(messages[0].text.contains("用户明确写下的情境与例外"))
        val user = messages[1].text
        assertTrue(user.contains("林晚"))
        assertTrue(user.contains("freeDescription"))
        assertFalse(user.contains("worldRules"))
        assertTrue(user.contains("阿明"))
    }

    @Test
    fun `parse accepts fenced json with explanation and normalizes traits`() {
        val raw = "好的，这是建议：\n```json\n" + """
        {
          "occupation": "独立插画师",
          "worldRules": "",
          "personalityTags": ["慢热", "爱吐槽", "爱吐槽"],
          "personalityTraits": {"social": -1, "humor": 9, "thinking": 0, "bogus": 1},
          "relationshipMode": "dynamic",
          "replyLength": "适中（3-6 句）",
          "unknownField": "ignored"
        }
        """.trimIndent() + "\n```"
        val result = RoleAiAssist.parseResponse(raw, base, RoleAiScope.FILL_BLANK, base)
        val suggestion = result.getOrThrow()
        val byKey = suggestion.fields.associateBy { it.key }
        assertEquals("独立插画师", byKey[RoleDraftKeys.OCCUPATION]?.proposed)
        assertFalse(byKey.containsKey(RoleDraftKeys.WORLD_RULES))
        assertEquals("慢热、爱吐槽", byKey[RoleDraftKeys.PERSONALITY_TAGS]?.proposed)
        assertEquals("内向—外向：略偏向内向；严肃—幽默：明显偏向幽默", byKey[RoleDraftKeys.PERSONALITY_TRAITS]?.proposed)
        assertEquals(RoleDraftKeys.RELATIONSHIP_DYNAMIC_TEXT, byKey[RoleDraftKeys.RELATIONSHIP_MODE]?.proposed)
        assertEquals("适中（3-6 句）", byKey[RoleDraftKeys.REPLY_LENGTH]?.proposed)
        // 已有内容的字段在 FILL_BLANK 下不被建议覆盖。
        assertFalse(byKey.containsKey(RoleDraftKeys.NAME))
    }

    @Test
    fun `parse rejects malformed or empty responses without changing draft`() {
        assertTrue(RoleAiAssist.parseResponse("我不是 JSON", base, RoleAiScope.FULL, base).isFailure)
        assertTrue(RoleAiAssist.parseResponse("{}", base, RoleAiScope.FULL, base).isFailure)
        // 字段与草稿完全相同：没有差异。
        val same = """{"name":"林晚","speakingStyle":"熟人面前爱吐槽"}"""
        assertTrue(RoleAiAssist.parseResponse(same, base, RoleAiScope.POLISH, base).isFailure)
    }

    @Test
    fun `full generation may propose name and polish only touches existing fields`() {
        val raw = """{"name":"林晚","newField":"x","occupation":"插画师","speakingStyle":"熟了以后爱吐槽，偶尔毒舌","freeDescription":"新写的描述"}"""
        val full = RoleAiAssist.parseResponse(raw, base, RoleAiScope.FULL, base).getOrThrow()
        assertTrue(full.fields.any { it.key == RoleDraftKeys.OCCUPATION })
        assertTrue(full.fields.any { it.key == RoleDraftKeys.SPEAKING_STYLE })
        assertTrue(full.fields.none { it.key == RoleDraftKeys.NAME }) // 未变

        val polish = RoleAiAssist.parseResponse(raw, base, RoleAiScope.POLISH, base).getOrThrow()
        val keys = polish.fields.map { it.key }
        assertTrue(keys.contains(RoleDraftKeys.SPEAKING_STYLE))
        assertTrue(keys.contains(RoleDraftKeys.FREE_DESCRIPTION))
        assertFalse(keys.contains(RoleDraftKeys.OCCUPATION)) // 原先为空，润色不补空
    }

    @Test
    fun `user edits during generation are not overwritten and stale fields are reported`() {
        val current = base.with(RoleDraftKeys.OCCUPATION, "我自己改成画师了").with(RoleDraftKeys.SIGNATURE, "改了签名")
        val raw = """{"occupation":"独立插画师","signature":"慢热插画师","interests":"看展"}"""
        val suggestion = RoleAiAssist.parseResponse(raw, base, RoleAiScope.FILL_BLANK, current).getOrThrow()
        val keys = suggestion.fields.map { it.key }
        // 生成期间用户已改动的字段（occupation）不进入建议；空字段 interests 仍可建议。
        assertFalse(keys.contains(RoleDraftKeys.OCCUPATION))
        assertTrue(keys.contains(RoleDraftKeys.INTERESTS))
        assertTrue(suggestion.staleFields.contains("对用户的称呼") || suggestion.staleFields.isNotEmpty())

        // 采用时只写入新字段，用户最新修改保留。
        val updated = RoleAiAssist.apply(current, suggestion, setOf(RoleDraftKeys.INTERESTS))
        assertEquals("我自己改成画师了", updated.occupationOrEmpty())
        assertEquals("看展", updated.profile.interests)
        assertEquals("改了签名", updated.signature)
    }

    @Test
    fun `checkAdoptable blocks overwriting concurrent edits and no-op adoptions`() {
        val raw = """{"occupation":"独立插画师"}"""
        val suggestion = RoleAiAssist.parseResponse(raw, base, RoleAiScope.FILL_BLANK, base).getOrThrow()
        val key = RoleDraftKeys.OCCUPATION
        assertTrue(RoleAiAssist.checkAdoptable(base, suggestion, key).ok)
        val edited = base.with(key, "我手动填的")
        val check = RoleAiAssist.checkAdoptable(edited, suggestion, key)
        assertFalse(check.ok)
        assertTrue(check.reason.contains("生成期间已被修改"))
        // 已采用的内容不再重复采用。
        val adopted = RoleAiAssist.apply(base, suggestion, setOf(key))
        assertFalse(RoleAiAssist.checkAdoptable(adopted, suggestion, key).ok)
    }

    @Test
    fun `apply adopts only selected keys and keeps others untouched`() {
        val raw = """{"occupation":"插画师","interests":"看展","values":"真诚"}"""
        val suggestion = RoleAiAssist.parseResponse(raw, base, RoleAiScope.FILL_BLANK, base).getOrThrow()
        val updated = RoleAiAssist.apply(base, suggestion, setOf(RoleDraftKeys.OCCUPATION))
        assertEquals("插画师", updated.profile.occupation)
        assertEquals("", updated.profile.interests)
        assertEquals("", updated.profile.values)
        assertEquals("林晚", updated.name)
    }

    @Test
    fun `field preview shows changed fragment`() {
        val suggestion = RoleAiFieldSuggestion(
            key = RoleDraftKeys.SPEAKING_STYLE, label = "交流风格", group = "表达习惯",
            original = "熟人面前爱吐槽", proposed = "熟人面前爱吐槽，偶尔毒舌但心软",
        )
        val preview = suggestion.preview()
        assertTrue(preview.contains("新："))
        assertTrue(preview.contains("偶尔毒舌"))
        val empty = RoleAiFieldSuggestion("k", "l", "g", "a", "a")
        assertEquals("", empty.preview())
    }

    @Test
    fun `background-only scope fills empty background fields and ignores personality`() {
        val raw = """{"worldLocation":"杭州","occupation":"插画师","personalityTags":["毒舌"],"catchphrases":"行吧","family":"和橘猫同住"}"""
        val suggestion = RoleAiAssist.parseResponse(raw, base, RoleAiScope.BACKGROUND, base).getOrThrow()
        val keys = suggestion.fields.map { it.key }
        assertTrue(keys.contains(RoleDraftKeys.WORLD_LOCATION))
        assertTrue(keys.contains(RoleDraftKeys.OCCUPATION))
        assertTrue(keys.contains(RoleDraftKeys.FAMILY))
        assertFalse(keys.contains(RoleDraftKeys.PERSONALITY_TAGS))
        assertFalse(keys.contains(RoleDraftKeys.CATCHPHRASES))
        // 已填写的背景字段不覆盖。
        val filled = base.with(RoleDraftKeys.WORLD_LOCATION, "北京")
        val second = RoleAiAssist.parseResponse(raw, filled, RoleAiScope.BACKGROUND, filled).getOrThrow()
        assertFalse(second.fields.any { it.key == RoleDraftKeys.WORLD_LOCATION })
    }

    @Test
    fun `trial prompt uses current draft and adds trial notice without persistence`() {
        val draft = base.with(RoleDraftKeys.CALL_SELF, "晚晚").with(RoleProfileField.CATCHPHRASES.key, "行吧")
        val messages = RoleAiAssist.buildTrialMessages(
            draft = draft,
            history = listOf(
                com.aichat.app.domain.model.ChatMessage.text(ChatRole.USER, "今天好累"),
            ),
            userName = "阿明",
        )
        assertEquals(2, messages.size)
        assertEquals(ChatRole.SYSTEM, messages[0].role)
        assertTrue(messages[0].text.contains("你自称「晚晚」。"))
        assertTrue(messages[0].text.contains("口头禅：行吧（自然偶用，不要每条重复）"))
        assertTrue(messages[0].text.contains("【试聊说明】"))
        assertTrue(messages[0].text.contains("不会写入正式聊天记录"))
        assertTrue(messages[1].text.contains("今天好累"))
    }

    @Test
    fun `preview friend maps draft fields and leaves model settings optional`() {
        val draft = base.with(RoleDraftKeys.CALL_USER, "阿明")
        val friend = RoleAiAssist.previewFriend(draft, id = "trial", createdAt = 1, updatedAt = 2, avatar = "🌷")
        assertEquals("林晚", friend.name)
        assertEquals("阿明", friend.callUser)
        assertEquals("熟人面前爱吐槽", friend.speakingStyle)
        assertNotNull(friend.profile)
        assertEquals("25 岁独立插画师，养了一只猫，最近在准备画展", friend.profile.freeDescription)
    }

    private fun RoleDraftData.occupationOrEmpty(): String = profile.occupation
}
