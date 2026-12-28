package com.aichat.app.domain.role

import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.prompt.PersonaFields
import com.aichat.app.domain.prompt.PromptBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleProfileTest {

    private val linWan = RoleProfile(
        occupation = "独立插画师",
        age = "25",
        appearanceDescription = "常穿宽松的亚麻衬衫，袖口沾着颜料",
        worldEra = "当代",
        worldLocation = "杭州",
        personalityTags = listOf("慢热", "熟悉后爱吐槽"),
        personalityTraits = mapOf("social" to -1, "humor" to 2, "thinking" to -2),
        strengths = "观察细致",
        weaknesses = "不太会拒绝别人",
        situationalBehavior = "刚认识时话少，熟络后会拿朋友开涮；画画卡住时会变得很安静",
        origin = "江南小城",
        family = "和一只叫团子的橘猫一起住",
        interests = "看展、手冲咖啡、逛旧书店",
        initialRelationship = "在旅行中认识的朋友",
        acquaintanceStory = "去年秋天在绍兴的青旅拼车时认识，一起迷了路",
        relationshipMode = RoleProfile.RELATIONSHIP_DYNAMIC,
        language = "中文",
        catchphrases = "行吧",
        exampleDialogues = "用户：好累。\n林晚：那就别画了，来陪我吐槽两句。",
        dailyRoutine = "上午睡觉，下午画画，晚上逛展览",
        shortTermPlans = "准备第一次个人画展",
        longTermDreams = "有自己的工作室",
        freeDescription = "林晚，25 岁，独立插画师。刚认识时慢热，熟了喜欢吐槽。",
    )

    @Test
    fun `blank profile produces no prompt and does not affect legacy friends`() {
        assertEquals("", RoleProfilePrompt.compose(RoleProfile()))
        assertTrue(RoleProfile().isBlank)
        val legacy = Friend(
            id = "f1", name = "小艾", avatar = "🙂", signature = "", status = "online",
            systemPrompt = "你是小艾。", greeting = "", createdAt = 0, updatedAt = 0,
            callSelf = "小艾", speakingStyle = "温柔",
        )
        val text = PersonaFields.compose(legacy)
        assertTrue(text.contains("【称呼】"))
        assertFalse(text.contains("【基本身份】"))
        assertFalse(text.contains("【核心性格】"))
    }

    @Test
    fun `compose includes open world personality relationship and life sections`() {
        val prompt = RoleProfilePrompt.compose(linWan)
        assertTrue(prompt.contains("【角色描述】林晚，25 岁"))
        assertTrue(prompt.contains("职业：独立插画师"))
        assertTrue(prompt.contains("时代：当代"))
        assertTrue(prompt.contains("性格标签：慢热、熟悉后爱吐槽"))
        assertTrue(prompt.contains("性格倾向："))
        assertTrue(prompt.contains("内向—外向：略偏向内向"))
        assertTrue(prompt.contains("情境表现：刚认识时话少"))
        assertTrue(prompt.contains("用户明确写下的具体情境描述和例外优先于一般性格倾向"))
        assertTrue(prompt.contains("初始关系：在旅行中认识的朋友"))
        assertTrue(prompt.contains("关系模式：动态发展"))
        assertTrue(prompt.contains("口头禅：行吧（自然偶用，不要每条重复）"))
        assertTrue(prompt.contains("示例对话（仅用于说明表达风格，不要逐字照搬）"))
        assertTrue(prompt.contains("长期梦想：有自己的工作室"))
    }

    @Test
    fun `persona prompt is appended after legacy fields and placeholders still work`() {
        val friend = Friend(
            id = "f1", name = "林晚", avatar = "🌷", signature = "", status = "online",
            systemPrompt = "你是{{char}}，正在和{{user}}聊天。", greeting = "嗨", createdAt = 0, updatedAt = 0,
            callSelf = "晚晚", speakingStyle = "慢热", profile = linWan,
        )
        val persona = PersonaFields.compose(friend)
        assertTrue(persona.contains("【交流风格】慢热"))
        assertTrue(persona.contains("【核心性格】"))
        val system = PromptBuilder.buildSystemPrompt(friend.systemPrompt, "林晚", "阿明", persona = persona)
        assertTrue(system.contains("你是林晚，正在和阿明聊天。"))
        assertTrue(system.contains("职业：独立插画师"))
    }

    @Test
    fun `fixed relationship mode is explicit and empty fields are omitted`() {
        val fixed = RoleProfile(relationshipMode = RoleProfile.RELATIONSHIP_FIXED, initialRelationship = "师徒")
        val prompt = RoleProfilePrompt.compose(fixed)
        assertTrue(prompt.contains("关系模式：固定关系"))
        assertFalse(prompt.contains("外貌形象"))
        assertFalse(prompt.contains("【核心性格】"))
    }

    @Test
    fun `codec round trips and tolerates unknown fields`() {
        val encoded = RoleProfileCodec.encode(linWan)
        assertEquals(linWan, RoleProfileCodec.decode(encoded))
        val legacyOrFuture = RoleProfileCodec.decode("""{"occupation":"画家","futureField":123}""")
        assertNotNull(legacyOrFuture)
        assertEquals("画家", legacyOrFuture!!.occupation)
        assertEquals(null, RoleProfileCodec.decode(null))
        assertFalse(RoleProfileCodec.exceedsLimit(linWan))
        assertTrue(RoleProfileCodec.exceedsLimit(RoleProfile(freeDescription = "长".repeat(RoleProfileCodec.MAX_TOTAL_CHARS + 1))))
    }

    @Test
    fun `personality traits normalize clamp and describe`() {
        val normalized = PersonalityTraits.normalize(mapOf("social" to 5, "humor" to 0, "unknown" to 2, "warmth" to -9))
        assertEquals(mapOf("social" to 2, "warmth" to -2), normalized)
        assertEquals("均衡", PersonalityTraits.label(PersonalityTraits.dimensions.first { it.id == "social" }, 0))
        assertEquals("明显偏向外向", PersonalityTraits.label(PersonalityTraits.dimensions.first { it.id == "social" }, 2))
        assertEquals("略偏向内向", PersonalityTraits.label(PersonalityTraits.dimensions.first { it.id == "social" }, -1))
    }

    @Test
    fun `conflict detection flags trait vs explicit text and respects override`() {
        val profile = RoleProfile(
            personalityTraits = mapOf("social" to -2),
            personalityTags = listOf("健谈"),
            situationalBehavior = "对熟人很外向，话痨一个",
        )
        val conflicts = RoleProfileConflicts.find(profile)
        assertTrue(conflicts.isNotEmpty())
        assertTrue(conflicts.all { it.traitLabel.contains("明显偏向内向") })
        assertTrue(conflicts.any { it.fieldLabel == "情境描述" })
        assertTrue(conflicts.first().message.contains("具体描述会优先于倾向生效"))

        // 方向一致时不报冲突。
        val consistent = RoleProfile(
            personalityTraits = mapOf("social" to -2, "humor" to -2),
            personalityTags = listOf("内向", "慢热", "严肃"),
        )
        assertTrue(RoleProfileConflicts.find(consistent).isEmpty())
    }

    @Test
    fun `draft read and with keep fields in sync with profile`() {
        val draft = RoleDraftData(name = "林晚").with(RoleDraftKeys.PERSONALITY_TAGS, "慢热、爱吐槽、慢热")
        assertEquals(listOf("慢热", "爱吐槽"), draft.profile.personalityTags)
        val withTraits = draft.with(RoleDraftKeys.PERSONALITY_TRAITS, "内向 明显、幽默 略、理性")
        assertEquals(mapOf("social" to -2, "humor" to 1, "thinking" to -1), withTraits.profile.personalityTraits)
        val dynamic = withTraits.with(RoleDraftKeys.RELATIONSHIP_MODE, "动态发展")
        assertTrue(dynamic.profile.isDynamicRelationship)
        assertEquals("动态发展", dynamic.read(RoleDraftKeys.RELATIONSHIP_MODE))
        val roundTrip = dynamic.with(RoleDraftKeys.PERSONALITY_TRAITS, dynamic.read(RoleDraftKeys.PERSONALITY_TRAITS))
        assertEquals(withTraits.profile.personalityTraits, roundTrip.profile.personalityTraits)
        assertTrue(RoleDraftKeys.splitTags("a, b，c; d").size == 4)
    }

    @Test
    fun `template plan detects conflicts and can preserve existing fields`() {
        val existing = RoleDraftData(
            name = "我的名字",
            speakingStyle = "我自己写的风格",
            profile = RoleProfile(occupation = "自定义职业"),
        )
        val template = RoleTemplateRegistry.find("companion")!!
        val fields = RoleTemplateRegistry.fieldsOf(template)
        val conflicts = RoleTemplatePlan.conflictingLabels(existing, fields)
        assertTrue(conflicts.contains("昵称"))
        assertTrue(conflicts.contains("交流风格"))

        val preserve = RoleTemplatePlan.apply(existing, fields, preserveExisting = true)
        assertEquals("我的名字", preserve.name)
        assertEquals("我自己写的风格", preserve.speakingStyle)
        assertEquals("陪你聊聊日常", preserve.signature)
        assertEquals("自定义职业", preserve.profile.occupation)

        val overwrite = RoleTemplatePlan.apply(existing, fields, preserveExisting = false)
        assertEquals("小暖", overwrite.name)
        assertEquals("温柔自然，像朋友一样聊天，不评判、不催促", overwrite.speakingStyle)
        assertEquals("自定义职业", overwrite.profile.occupation)
    }
}
