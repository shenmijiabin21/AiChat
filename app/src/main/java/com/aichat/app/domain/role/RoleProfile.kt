package com.aichat.app.domain.role

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 角色扩展资料（P5 自由创造角色）：存储于 friends.profileJson，单列 JSON 向后兼容。
 * 所有字段可留空；留空时不会进入提示词，旧好友行为保持不变。
 */
@Serializable
data class RoleProfile(
    // 基本身份
    val age: String = "",
    val birthday: String = "",
    val gender: String = "",
    val species: String = "",
    val occupation: String = "",
    // 外貌形象
    val height: String = "",
    val hairstyle: String = "",
    val clothing: String = "",
    val appearanceFeatures: String = "",
    val appearanceDescription: String = "",
    // 世界观
    val worldEra: String = "",
    val worldLocation: String = "",
    val livingEnvironment: String = "",
    val worldRules: String = "",
    val knowledgeBoundary: String = "",
    // 核心性格
    val personalityTags: List<String> = emptyList(),
    /** 倾向参数：维度 id -> -2..2；非 0 才会进入提示词。 */
    val personalityTraits: Map<String, Int> = emptyMap(),
    val strengths: String = "",
    val weaknesses: String = "",
    val values: String = "",
    val principles: String = "",
    val situationalBehavior: String = "",
    // 个人经历
    val origin: String = "",
    val upbringing: String = "",
    val family: String = "",
    val importantPeople: String = "",
    val workStudyExperience: String = "",
    val lifeTurningPoint: String = "",
    // 偏好与特长
    val interests: String = "",
    val likesDislikes: String = "",
    val specialties: String = "",
    val caresAbout: String = "",
    // 双方关系
    val initialRelationship: String = "",
    val acquaintanceStory: String = "",
    /** fixed：固定关系；dynamic：动态发展；空串表示尚未选择（草稿默认显示固定）。 */
    val relationshipMode: String = "",
    val relationshipBoundaries: String = "",
    // 表达习惯
    val language: String = "",
    val catchphrases: String = "",
    val expressions: String = "",
    val exampleDialogues: String = "",
    // 生活与目标
    val dailyRoutine: String = "",
    val frequentPlaces: String = "",
    val familyAndFriends: String = "",
    val recentWorries: String = "",
    val shortTermPlans: String = "",
    val longTermDreams: String = "",
    // 行为与能力
    val proactiveTendency: String = "",
    val replyPacing: String = "",
    // 自定义设定
    val freeDescription: String = "",
    val specialRequirements: String = "",
    val behaviorBoundaries: String = "",
) {
    val isDynamicRelationship: Boolean get() = relationshipMode == RELATIONSHIP_DYNAMIC

    /** 草稿显示用：未选择时按固定关系显示。 */
    val showsDynamicRelationship: Boolean get() = isDynamicRelationship

    val isBlank: Boolean
        get() = RoleProfileField.entries.all { textOf(it).isBlank() } &&
            personalityTags.isEmpty() &&
            PersonalityTraits.normalize(personalityTraits).isEmpty() &&
            relationshipMode.isBlank()

    fun textOf(field: RoleProfileField): String = when (field) {
        RoleProfileField.AGE -> age
        RoleProfileField.BIRTHDAY -> birthday
        RoleProfileField.GENDER -> gender
        RoleProfileField.SPECIES -> species
        RoleProfileField.OCCUPATION -> occupation
        RoleProfileField.HEIGHT -> height
        RoleProfileField.HAIRSTYLE -> hairstyle
        RoleProfileField.CLOTHING -> clothing
        RoleProfileField.APPEARANCE_FEATURES -> appearanceFeatures
        RoleProfileField.APPEARANCE_DESCRIPTION -> appearanceDescription
        RoleProfileField.WORLD_ERA -> worldEra
        RoleProfileField.WORLD_LOCATION -> worldLocation
        RoleProfileField.LIVING_ENVIRONMENT -> livingEnvironment
        RoleProfileField.WORLD_RULES -> worldRules
        RoleProfileField.KNOWLEDGE_BOUNDARY -> knowledgeBoundary
        RoleProfileField.STRENGTHS -> strengths
        RoleProfileField.WEAKNESSES -> weaknesses
        RoleProfileField.VALUES -> values
        RoleProfileField.PRINCIPLES -> principles
        RoleProfileField.SITUATIONAL_BEHAVIOR -> situationalBehavior
        RoleProfileField.ORIGIN -> origin
        RoleProfileField.UPBRINGING -> upbringing
        RoleProfileField.FAMILY -> family
        RoleProfileField.IMPORTANT_PEOPLE -> importantPeople
        RoleProfileField.WORK_STUDY_EXPERIENCE -> workStudyExperience
        RoleProfileField.LIFE_TURNING_POINT -> lifeTurningPoint
        RoleProfileField.INTERESTS -> interests
        RoleProfileField.LIKES_DISLIKES -> likesDislikes
        RoleProfileField.SPECIALTIES -> specialties
        RoleProfileField.CARES_ABOUT -> caresAbout
        RoleProfileField.INITIAL_RELATIONSHIP -> initialRelationship
        RoleProfileField.ACQUAINTANCE_STORY -> acquaintanceStory
        RoleProfileField.RELATIONSHIP_BOUNDARIES -> relationshipBoundaries
        RoleProfileField.LANGUAGE -> language
        RoleProfileField.CATCHPHRASES -> catchphrases
        RoleProfileField.EXPRESSIONS -> expressions
        RoleProfileField.EXAMPLE_DIALOGUES -> exampleDialogues
        RoleProfileField.DAILY_ROUTINE -> dailyRoutine
        RoleProfileField.FREQUENT_PLACES -> frequentPlaces
        RoleProfileField.FAMILY_AND_FRIENDS -> familyAndFriends
        RoleProfileField.RECENT_WORRIES -> recentWorries
        RoleProfileField.SHORT_TERM_PLANS -> shortTermPlans
        RoleProfileField.LONG_TERM_DREAMS -> longTermDreams
        RoleProfileField.PROACTIVE_TENDENCY -> proactiveTendency
        RoleProfileField.REPLY_PACING -> replyPacing
        RoleProfileField.FREE_DESCRIPTION -> freeDescription
        RoleProfileField.SPECIAL_REQUIREMENTS -> specialRequirements
        RoleProfileField.BEHAVIOR_BOUNDARIES -> behaviorBoundaries
    }

    fun with(field: RoleProfileField, value: String): RoleProfile = when (field) {
        RoleProfileField.AGE -> copy(age = value)
        RoleProfileField.BIRTHDAY -> copy(birthday = value)
        RoleProfileField.GENDER -> copy(gender = value)
        RoleProfileField.SPECIES -> copy(species = value)
        RoleProfileField.OCCUPATION -> copy(occupation = value)
        RoleProfileField.HEIGHT -> copy(height = value)
        RoleProfileField.HAIRSTYLE -> copy(hairstyle = value)
        RoleProfileField.CLOTHING -> copy(clothing = value)
        RoleProfileField.APPEARANCE_FEATURES -> copy(appearanceFeatures = value)
        RoleProfileField.APPEARANCE_DESCRIPTION -> copy(appearanceDescription = value)
        RoleProfileField.WORLD_ERA -> copy(worldEra = value)
        RoleProfileField.WORLD_LOCATION -> copy(worldLocation = value)
        RoleProfileField.LIVING_ENVIRONMENT -> copy(livingEnvironment = value)
        RoleProfileField.WORLD_RULES -> copy(worldRules = value)
        RoleProfileField.KNOWLEDGE_BOUNDARY -> copy(knowledgeBoundary = value)
        RoleProfileField.STRENGTHS -> copy(strengths = value)
        RoleProfileField.WEAKNESSES -> copy(weaknesses = value)
        RoleProfileField.VALUES -> copy(values = value)
        RoleProfileField.PRINCIPLES -> copy(principles = value)
        RoleProfileField.SITUATIONAL_BEHAVIOR -> copy(situationalBehavior = value)
        RoleProfileField.ORIGIN -> copy(origin = value)
        RoleProfileField.UPBRINGING -> copy(upbringing = value)
        RoleProfileField.FAMILY -> copy(family = value)
        RoleProfileField.IMPORTANT_PEOPLE -> copy(importantPeople = value)
        RoleProfileField.WORK_STUDY_EXPERIENCE -> copy(workStudyExperience = value)
        RoleProfileField.LIFE_TURNING_POINT -> copy(lifeTurningPoint = value)
        RoleProfileField.INTERESTS -> copy(interests = value)
        RoleProfileField.LIKES_DISLIKES -> copy(likesDislikes = value)
        RoleProfileField.SPECIALTIES -> copy(specialties = value)
        RoleProfileField.CARES_ABOUT -> copy(caresAbout = value)
        RoleProfileField.INITIAL_RELATIONSHIP -> copy(initialRelationship = value)
        RoleProfileField.ACQUAINTANCE_STORY -> copy(acquaintanceStory = value)
        RoleProfileField.RELATIONSHIP_BOUNDARIES -> copy(relationshipBoundaries = value)
        RoleProfileField.LANGUAGE -> copy(language = value)
        RoleProfileField.CATCHPHRASES -> copy(catchphrases = value)
        RoleProfileField.EXPRESSIONS -> copy(expressions = value)
        RoleProfileField.EXAMPLE_DIALOGUES -> copy(exampleDialogues = value)
        RoleProfileField.DAILY_ROUTINE -> copy(dailyRoutine = value)
        RoleProfileField.FREQUENT_PLACES -> copy(frequentPlaces = value)
        RoleProfileField.FAMILY_AND_FRIENDS -> copy(familyAndFriends = value)
        RoleProfileField.RECENT_WORRIES -> copy(recentWorries = value)
        RoleProfileField.SHORT_TERM_PLANS -> copy(shortTermPlans = value)
        RoleProfileField.LONG_TERM_DREAMS -> copy(longTermDreams = value)
        RoleProfileField.PROACTIVE_TENDENCY -> copy(proactiveTendency = value)
        RoleProfileField.REPLY_PACING -> copy(replyPacing = value)
        RoleProfileField.FREE_DESCRIPTION -> copy(freeDescription = value)
        RoleProfileField.SPECIAL_REQUIREMENTS -> copy(specialRequirements = value)
        RoleProfileField.BEHAVIOR_BOUNDARIES -> copy(behaviorBoundaries = value)
    }

    companion object {
        const val RELATIONSHIP_FIXED = "fixed"
        const val RELATIONSHIP_DYNAMIC = "dynamic"
    }
}

/** 角色资料中的可编辑文本字段（顺序即表单展示顺序）。 */
enum class RoleProfileField(val key: String, val label: String, val group: String) {
    // 基本身份
    AGE("age", "年龄", "基本身份"),
    BIRTHDAY("birthday", "生日", "基本身份"),
    GENDER("gender", "性别", "基本身份"),
    SPECIES("species", "种族", "基本身份"),
    OCCUPATION("occupation", "职业", "基本身份"),
    // 外貌形象
    HEIGHT("height", "身高", "外貌形象"),
    HAIRSTYLE("hairstyle", "发型", "外貌形象"),
    CLOTHING("clothing", "衣着", "外貌形象"),
    APPEARANCE_FEATURES("appearanceFeatures", "外貌特征", "外貌形象"),
    APPEARANCE_DESCRIPTION("appearanceDescription", "形象描述", "外貌形象"),
    // 世界观
    WORLD_ERA("worldEra", "时代", "世界观"),
    WORLD_LOCATION("worldLocation", "地点", "世界观"),
    LIVING_ENVIRONMENT("livingEnvironment", "生活环境", "世界观"),
    WORLD_RULES("worldRules", "世界规则", "世界观"),
    KNOWLEDGE_BOUNDARY("knowledgeBoundary", "知识边界", "世界观"),
    // 核心性格
    STRENGTHS("strengths", "优点", "核心性格"),
    WEAKNESSES("weaknesses", "缺点", "核心性格"),
    VALUES("values", "价值观", "核心性格"),
    PRINCIPLES("principles", "处事原则", "核心性格"),
    SITUATIONAL_BEHAVIOR("situationalBehavior", "情境描述", "核心性格"),
    // 个人经历
    ORIGIN("origin", "出身", "个人经历"),
    UPBRINGING("upbringing", "成长", "个人经历"),
    FAMILY("family", "家庭", "个人经历"),
    IMPORTANT_PEOPLE("importantPeople", "重要人物", "个人经历"),
    WORK_STUDY_EXPERIENCE("workStudyExperience", "工作或学习经历", "个人经历"),
    LIFE_TURNING_POINT("lifeTurningPoint", "人生转折", "个人经历"),
    // 偏好与特长
    INTERESTS("interests", "兴趣", "偏好与特长"),
    LIKES_DISLIKES("likesDislikes", "喜恶", "偏好与特长"),
    SPECIALTIES("specialties", "擅长领域", "偏好与特长"),
    CARES_ABOUT("caresAbout", "在意的事情", "偏好与特长"),
    // 双方关系
    INITIAL_RELATIONSHIP("initialRelationship", "初始关系", "双方关系"),
    ACQUAINTANCE_STORY("acquaintanceStory", "相识经历", "双方关系"),
    RELATIONSHIP_BOUNDARIES("relationshipBoundaries", "相处边界", "双方关系"),
    // 表达习惯
    LANGUAGE("language", "语言", "表达习惯"),
    CATCHPHRASES("catchphrases", "口头禅", "表达习惯"),
    EXPRESSIONS("expressions", "表情/语气习惯", "表达习惯"),
    EXAMPLE_DIALOGUES("exampleDialogues", "示例对话", "表达习惯"),
    // 生活与目标
    DAILY_ROUTINE("dailyRoutine", "作息", "生活与目标"),
    FREQUENT_PLACES("frequentPlaces", "常去地点", "生活与目标"),
    FAMILY_AND_FRIENDS("familyAndFriends", "家人和朋友", "生活与目标"),
    RECENT_WORRIES("recentWorries", "近期烦恼", "生活与目标"),
    SHORT_TERM_PLANS("shortTermPlans", "短期计划", "生活与目标"),
    LONG_TERM_DREAMS("longTermDreams", "长期梦想", "生活与目标"),
    // 行为与能力
    PROACTIVE_TENDENCY("proactiveTendency", "主动倾向", "行为与能力"),
    REPLY_PACING("replyPacing", "回复节奏", "行为与能力"),
    // 自定义设定
    FREE_DESCRIPTION("freeDescription", "自由描述", "自定义设定"),
    SPECIAL_REQUIREMENTS("specialRequirements", "特殊要求", "自定义设定"),
    BEHAVIOR_BOUNDARIES("behaviorBoundaries", "行为边界", "自定义设定");

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun byKey(key: String): RoleProfileField? = byKey[key]
    }
}

data class TraitDimension(val id: String, val left: String, val right: String)

/** 性格倾向参数：可留空，非 0 值表示偏向某一侧。 */
object PersonalityTraits {
    const val MIN = -2
    const val MAX = 2

    val dimensions: List<TraitDimension> = listOf(
        TraitDimension("social", "内向", "外向"),
        TraitDimension("thinking", "理性", "感性"),
        TraitDimension("humor", "严肃", "幽默"),
        TraitDimension("initiative", "被动", "主动"),
        TraitDimension("warmth", "克制", "热情"),
        TraitDimension("directness", "直接", "委婉"),
        TraitDimension("independence", "独立", "依赖"),
        TraitDimension("energy", "稳重", "活泼"),
    )

    private val byId = dimensions.associateBy { it.id }

    fun normalize(raw: Map<String, Int>): Map<String, Int> =
        raw.mapNotNull { (id, value) ->
            if (id !in byId) null else id to value.coerceIn(MIN, MAX)
        }.toMap().filterValues { it != 0 }

    fun label(dimension: TraitDimension, value: Int): String {
        val clamped = value.coerceIn(MIN, MAX)
        if (clamped == 0) return "均衡"
        val side = if (clamped > 0) dimension.right else dimension.left
        val strength = if (kotlin.math.abs(clamped) >= 2) "明显偏向" else "略偏向"
        return "$strength$side"
    }

    /** 供预览和差异比较使用的可读文本。 */
    fun text(raw: Map<String, Int>): String {
        val normalized = normalize(raw)
        return dimensions.filter { (normalized[it.id] ?: 0) != 0 }.joinToString("；") { dim ->
            "${dim.left}—${dim.right}：${label(dim, normalized.getValue(dim.id))}"
        }
    }

    /** 解析自由文本中的倾向描述，如「内向 明显」「外向」「social=-1」；无匹配返回空 map。 */
    fun parseText(raw: String): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        raw.split('、', ',', '，', ';', '；', '\n', '；', '。').forEach { part ->
            val item = part.trim()
            if (item.isEmpty()) return@forEach
            val strength = item.contains("明显") || item.contains("非常") || item.contains("很") && !item.contains("不明显")
            val numeric = Regex("([+-]?\\d+)").find(item)?.groupValues?.get(1)?.toIntOrNull()
            val dimension = dimensions.firstOrNull { dim ->
                item.contains(dim.left) || item.contains(dim.right) ||
                    Regex("(^|[^a-zA-Z])${Regex.escape(dim.id)}([^a-zA-Z]|$)", RegexOption.IGNORE_CASE).containsMatchIn(item)
            } ?: return@forEach
            // 回读 PersonalityTraits.text() 生成的「略偏向X / 明显偏向X」时，以「偏向」后面的那一侧为准。
            val biasedRight = item.contains("偏向${dimension.right}")
            val biasedLeft = item.contains("偏向${dimension.left}")
            val right = item.indexOf(dimension.right).let { if (it < 0) Int.MAX_VALUE else it }
            val left = item.indexOf(dimension.left).let { if (it < 0) Int.MAX_VALUE else it }
            val value = when {
                numeric != null -> numeric.coerceIn(MIN, MAX)
                biasedRight -> if (strength) 2 else 1
                biasedLeft -> if (strength) -2 else -1
                right == Int.MAX_VALUE && left == Int.MAX_VALUE -> 0
                right < left -> if (strength) 2 else 1
                left < right -> if (strength) -2 else -1
                else -> 0
            }
            if (value != 0) result[dimension.id] = value
        }
        return normalize(result)
    }
}

object RoleProfileCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(profile: RoleProfile): String = json.encodeToString(profile)

    fun decode(raw: String?): RoleProfile? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<RoleProfile>(raw) }.getOrNull()
    }

    /** 单条角色资料允许的最大总字符数（与备份/配置包校验共用）。 */
    const val MAX_TOTAL_CHARS = 40_000

    fun totalChars(profile: RoleProfile): Int =
        RoleProfileField.entries.sumOf { profile.textOf(it).length } +
            profile.personalityTags.sumOf { it.length } +
            profile.personalityTraits.size * 12

    fun exceedsLimit(profile: RoleProfile): Boolean = totalChars(profile) > MAX_TOTAL_CHARS
}

/**
 * 角色资料按用途拆分的提示段落（P6-01）：
 * 超预算时可独立取舍——表达习惯与性格优先于长篇背景，避免整段被尾部截断。
 */
data class RoleProfileSections(
    val identity: String,
    val expression: String,
    val personality: String,
    val background: String,
) {
    val text: String get() = listOf(identity, expression, personality, background).filter { it.isNotBlank() }.joinToString("\n")
}

/** 把扩展角色资料组合成系统提示中的独立段落；全部为空时返回空串。 */
object RoleProfilePrompt {
    fun compose(profile: RoleProfile): String = composeSections(profile).text

    fun composeSections(profile: RoleProfile): RoleProfileSections {
        if (profile.isBlank) return RoleProfileSections("", "", "", "")
        val identityParts = mutableListOf<String>()
        val expressionParts = mutableListOf<String>()
        val personalityParts = mutableListOf<String>()
        val backgroundParts = mutableListOf<String>()

        profile.freeDescription.trim().takeIf { it.isNotEmpty() }?.let {
            identityParts += "【角色描述】$it"
        }

        fun section(title: String, lines: List<Pair<String, String>>, target: MutableList<String>) {
            if (lines.isEmpty()) return
            target += buildString {
                append("【").append(title).append("】\n")
                lines.forEach { (label, value) -> append(label).append("：").append(value).append('\n') }
            }.trimEnd()
        }

        fun line(label: String, value: String): Pair<String, String>? =
            value.trim().takeIf { it.isNotEmpty() }?.let { label to it }

        section(
            "基本身份",
            listOfNotNull(
                line("年龄", profile.age),
                line("生日", profile.birthday),
                line("性别", profile.gender),
                line("种族", profile.species),
                line("职业", profile.occupation),
            ),
            identityParts,
        )
        section(
            "外貌形象",
            listOfNotNull(
                line("身高", profile.height),
                line("发型", profile.hairstyle),
                line("衣着", profile.clothing),
                line("外貌特征", profile.appearanceFeatures),
                line("形象描述", profile.appearanceDescription),
            ),
            backgroundParts,
        )
        section(
            "世界观",
            listOfNotNull(
                line("时代", profile.worldEra),
                line("地点", profile.worldLocation),
                line("生活环境", profile.livingEnvironment),
                line("世界规则", profile.worldRules),
                line("知识边界", profile.knowledgeBoundary),
            ),
            backgroundParts,
        )

        val personalityLines = listOfNotNull(
            profile.personalityTags.takeIf { it.isNotEmpty() }?.let { "性格标签" to it.joinToString("、") },
            PersonalityTraits.text(profile.personalityTraits).takeIf { it.isNotEmpty() }?.let { "性格倾向" to it },
            line("优点", profile.strengths),
            line("缺点", profile.weaknesses),
            line("价值观", profile.values),
            line("处事原则", profile.principles),
            line("情境表现", profile.situationalBehavior),
        )
        if (personalityLines.isNotEmpty()) {
            personalityParts += buildString {
                append("【核心性格】\n")
                personalityLines.forEach { (label, value) -> append(label).append("：").append(value).append('\n') }
                append("性格要求：用户明确写下的具体情境描述和例外优先于一般性格倾向；")
                append("让性格体现在关注点、表达节奏和应对方式上，不要每条消息机械重复标签、口头禅或示例台词。")
            }
        }

        section(
            "个人经历",
            listOfNotNull(
                line("出身", profile.origin),
                line("成长", profile.upbringing),
                line("家庭", profile.family),
                line("重要人物", profile.importantPeople),
                line("工作或学习经历", profile.workStudyExperience),
                line("人生转折", profile.lifeTurningPoint),
            ),
            backgroundParts,
        )
        section(
            "偏好与特长",
            listOfNotNull(
                line("兴趣", profile.interests),
                line("喜恶", profile.likesDislikes),
                line("擅长领域", profile.specialties),
                line("在意的事情", profile.caresAbout),
            ),
            personalityParts,
        )

        val hasMode = profile.relationshipMode.isNotBlank()
        val relationshipLines = listOfNotNull(
            line("初始关系", profile.initialRelationship),
            line("相识经历", profile.acquaintanceStory),
            if (hasMode) {
                "关系模式" to if (profile.isDynamicRelationship) {
                    "动态发展（从初始关系出发，可随相处自然变化，但不要突然改变核心立场）"
                } else {
                    "固定关系（保持初始关系定位，不主动升级、改变或自称其他关系）"
                }
            } else null,
            line("相处边界", profile.relationshipBoundaries),
        )
        if (relationshipLines.isNotEmpty()) {
            personalityParts += buildString {
                append("【双方关系】\n")
                relationshipLines.forEach { (label, value) -> append(label).append("：").append(value).append('\n') }
            }.trimEnd()
        }

        val expressionLines = listOfNotNull(
            line("语言", profile.language),
            profile.catchphrases.trim().takeIf { it.isNotEmpty() }?.let { "口头禅" to "$it（自然偶用，不要每条重复）" },
            line("表情/语气习惯", profile.expressions),
            profile.exampleDialogues.trim().takeIf { it.isNotEmpty() }?.let {
                "示例对话（仅用于说明表达风格，不要逐字照搬）" to "\n$it"
            },
        )
        section("表达习惯", expressionLines, expressionParts)

        section(
            "生活与目标",
            listOfNotNull(
                line("作息", profile.dailyRoutine),
                line("常去地点", profile.frequentPlaces),
                line("家人和朋友", profile.familyAndFriends),
                line("近期烦恼", profile.recentWorries),
                line("短期计划", profile.shortTermPlans),
                line("长期梦想", profile.longTermDreams),
            ),
            backgroundParts,
        )
        section(
            "行为方式",
            listOfNotNull(
                line("主动倾向", profile.proactiveTendency),
                line("回复节奏", profile.replyPacing),
            ),
            personalityParts,
        )
        section(
            "自定义设定",
            listOfNotNull(
                line("特殊要求", profile.specialRequirements),
                line("行为边界", profile.behaviorBoundaries),
            ),
            identityParts,
        )
        return RoleProfileSections(
            identity = identityParts.joinToString("\n"),
            expression = expressionParts.joinToString("\n"),
            personality = personalityParts.joinToString("\n"),
            background = backgroundParts.joinToString("\n"),
        )
    }
}

data class RoleProfileConflict(val fieldLabel: String, val traitLabel: String, val message: String)

/**
 * 本地简单冲突检查：性格倾向与文字描述中的关键词方向相反时在预览中标出。
 * 仅作提示，不阻止保存；提示词始终以用户写下的具体描述优先。
 */
object RoleProfileConflicts {
    private val textSources = listOf(
        "性格标签" to { p: RoleProfile -> p.personalityTags.joinToString("、") },
        "情境描述" to { p: RoleProfile -> p.situationalBehavior },
        "自由描述" to { p: RoleProfile -> p.freeDescription },
    )

    private data class Rule(
        val dimensionId: String,
        val negativeKeywords: List<String>,
        val positiveKeywords: List<String>,
    )

    private val rules = listOf(
        Rule(
            "social",
            negativeKeywords = listOf("外向", "健谈", "话痨", "自来熟", "爱热闹", "社牛"),
            positiveKeywords = listOf("内向", "社恐", "不爱说话", "沉默寡言", "慢热"),
        ),
        Rule(
            "humor",
            negativeKeywords = listOf("幽默", "爱开玩笑", "段子", "搞笑", "风趣"),
            positiveKeywords = listOf("严肃", "不苟言笑", "一本正经"),
        ),
        Rule(
            "directness",
            negativeKeywords = listOf("委婉", "含蓄", "拐弯抹角"),
            positiveKeywords = listOf("直来直去", "有话直说", "直接了当", "坦率"),
        ),
        Rule(
            "warmth",
            negativeKeywords = listOf("热情", "黏人", "热烈"),
            positiveKeywords = listOf("克制", "高冷", "疏离"),
        ),
    )

    fun find(profile: RoleProfile, extraTexts: Map<String, String> = emptyMap()): List<RoleProfileConflict> {
        val traits = PersonalityTraits.normalize(profile.personalityTraits)
        if (traits.isEmpty()) return emptyList()
        val sources = textSources.map { (label, getter) -> label to getter(profile) } + extraTexts.entries.map { it.key to it.value }
        val result = mutableListOf<RoleProfileConflict>()
        rules.forEach { rule ->
            val value = traits[rule.dimensionId] ?: return@forEach
            val dimension = PersonalityTraits.dimensions.first { it.id == rule.dimensionId }
            val traitLabel = "${dimension.left}—${dimension.right}：${PersonalityTraits.label(dimension, value)}"
            // 偏右（正值）时寻找左侧关键词；偏左（负值）时寻找右侧关键词。
            val expectedConflicts = if (value > 0) rule.positiveKeywords else rule.negativeKeywords
            val otherSide = if (value > 0) dimension.left else dimension.right
            val inTrait = if (value > 0) dimension.right else dimension.left
            sources.forEach { (sourceLabel, text) ->
                if (text.isBlank()) return@forEach
                if (expectedConflicts.any { text.contains(it) }) {
                    result += RoleProfileConflict(
                        fieldLabel = sourceLabel,
                        traitLabel = traitLabel,
                        message = "倾向为「$traitLabel」，但「$sourceLabel」出现了「$otherSide」的描述。具体描述会优先于倾向生效，可调整其中一项或沿用原文。",
                    )
                }
            }
        }
        return result
    }
}

object RoleDraftKeys {
    const val NAME = "name"
    const val SIGNATURE = "signature"
    const val SYSTEM_PROMPT = "systemPrompt"
    const val GREETING = "greeting"
    const val CALL_SELF = "callSelf"
    const val CALL_USER = "callUser"
    const val SPEAKING_STYLE = "speakingStyle"
    const val REPLY_LENGTH = "replyLength"
    const val BACKGROUND_STORY = "backgroundStory"
    const val PERSONALITY_TAGS = "personalityTags"
    const val PERSONALITY_TRAITS = "personalityTraits"
    const val RELATIONSHIP_MODE = "relationshipMode"

    const val RELATIONSHIP_FIXED_TEXT = "固定关系"
    const val RELATIONSHIP_DYNAMIC_TEXT = "动态发展"

    // 扩展资料各字段 key 的快捷入口，供提示词/测试按 RoleDraftKeys.XXX 引用。
    const val AGE = "age"
    const val BIRTHDAY = "birthday"
    const val GENDER = "gender"
    const val SPECIES = "species"
    const val OCCUPATION = "occupation"
    const val HEIGHT = "height"
    const val HAIRSTYLE = "hairstyle"
    const val CLOTHING = "clothing"
    const val APPEARANCE_FEATURES = "appearanceFeatures"
    const val APPEARANCE_DESCRIPTION = "appearanceDescription"
    const val WORLD_ERA = "worldEra"
    const val WORLD_LOCATION = "worldLocation"
    const val LIVING_ENVIRONMENT = "livingEnvironment"
    const val WORLD_RULES = "worldRules"
    const val KNOWLEDGE_BOUNDARY = "knowledgeBoundary"
    const val STRENGTHS = "strengths"
    const val WEAKNESSES = "weaknesses"
    const val VALUES = "values"
    const val PRINCIPLES = "principles"
    const val SITUATIONAL_BEHAVIOR = "situationalBehavior"
    const val ORIGIN = "origin"
    const val UPBRINGING = "upbringing"
    const val FAMILY = "family"
    const val IMPORTANT_PEOPLE = "importantPeople"
    const val WORK_STUDY_EXPERIENCE = "workStudyExperience"
    const val LIFE_TURNING_POINT = "lifeTurningPoint"
    const val INTERESTS = "interests"
    const val LIKES_DISLIKES = "likesDislikes"
    const val SPECIALTIES = "specialties"
    const val CARES_ABOUT = "caresAbout"
    const val INITIAL_RELATIONSHIP = "initialRelationship"
    const val ACQUAINTANCE_STORY = "acquaintanceStory"
    const val RELATIONSHIP_BOUNDARIES = "relationshipBoundaries"
    const val LANGUAGE = "language"
    const val CATCHPHRASES = "catchphrases"
    const val EXPRESSIONS = "expressions"
    const val EXAMPLE_DIALOGUES = "exampleDialogues"
    const val DAILY_ROUTINE = "dailyRoutine"
    const val FREQUENT_PLACES = "frequentPlaces"
    const val FAMILY_AND_FRIENDS = "familyAndFriends"
    const val RECENT_WORRIES = "recentWorries"
    const val SHORT_TERM_PLANS = "shortTermPlans"
    const val LONG_TERM_DREAMS = "longTermDreams"
    const val PROACTIVE_TENDENCY = "proactiveTendency"
    const val REPLY_PACING = "replyPacing"
    const val FREE_DESCRIPTION = "freeDescription"
    const val SPECIAL_REQUIREMENTS = "specialRequirements"
    const val BEHAVIOR_BOUNDARIES = "behaviorBoundaries"

    fun normalizeRelationshipMode(value: String): String = when {
        value.isBlank() -> ""
        value.contains("动态") || value.equals(RoleProfile.RELATIONSHIP_DYNAMIC, ignoreCase = true) -> RoleProfile.RELATIONSHIP_DYNAMIC
        else -> RoleProfile.RELATIONSHIP_FIXED
    }

    fun splitTags(value: String): List<String> =
        value.split('、', ',', '，', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)

    fun splitTraits(value: String): Map<String, Int> =
        PersonalityTraits.parseText(value)
}

data class RoleDraftField(val key: String, val label: String, val group: String)

/** 角色草稿的可编辑数据快照（基本信息 + 扩展资料），供 AI 差异比较与模板冲突检查复用。 */
data class RoleDraftData(
    val name: String = "",
    val signature: String = "",
    val systemPrompt: String = "",
    val greeting: String = "",
    val callSelf: String = "",
    val callUser: String = "",
    val speakingStyle: String = "",
    val replyLength: String = "",
    val backgroundStory: String = "",
    val profile: RoleProfile = RoleProfile(),
) {
    /** 所有可编辑文本字段（顺序即表单分组顺序），供 AI 生成与差异展示使用。 */
    fun fields(): List<RoleDraftField> = buildList {
        add(RoleDraftField(RoleDraftKeys.NAME, "昵称", "基本资料"))
        add(RoleDraftField(RoleDraftKeys.SIGNATURE, "个性签名", "基本资料"))
        add(RoleDraftField(RoleDraftKeys.CALL_SELF, "自称", "表达习惯"))
        add(RoleDraftField(RoleDraftKeys.CALL_USER, "对用户的称呼", "表达习惯"))
        add(RoleDraftField(RoleDraftKeys.SPEAKING_STYLE, "交流风格", "表达习惯"))
        add(RoleDraftField(RoleDraftKeys.REPLY_LENGTH, "回复长度", "表达习惯"))
        add(RoleDraftField(RoleDraftKeys.GREETING, "开场白", "表达习惯"))
        add(RoleDraftField(RoleDraftKeys.BACKGROUND_STORY, "角色背景", "个人经历"))
        RoleProfileField.entries.forEach { field ->
            if (field == RoleProfileField.STRENGTHS) {
                add(RoleDraftField(RoleDraftKeys.PERSONALITY_TAGS, "性格标签", field.group))
                add(RoleDraftField(RoleDraftKeys.PERSONALITY_TRAITS, "性格倾向", field.group))
            }
            if (field == RoleProfileField.INITIAL_RELATIONSHIP) {
                add(RoleDraftField(RoleDraftKeys.RELATIONSHIP_MODE, "关系模式", field.group))
            }
            add(RoleDraftField(field.key, field.label, field.group))
        }
        add(RoleDraftField(RoleDraftKeys.SYSTEM_PROMPT, "高级系统提示词", "自定义设定"))
    }

    fun read(key: String): String = when (key) {
        RoleDraftKeys.NAME -> name
        RoleDraftKeys.SIGNATURE -> signature
        RoleDraftKeys.SYSTEM_PROMPT -> systemPrompt
        RoleDraftKeys.GREETING -> greeting
        RoleDraftKeys.CALL_SELF -> callSelf
        RoleDraftKeys.CALL_USER -> callUser
        RoleDraftKeys.SPEAKING_STYLE -> speakingStyle
        RoleDraftKeys.REPLY_LENGTH -> replyLength
        RoleDraftKeys.BACKGROUND_STORY -> backgroundStory
        RoleDraftKeys.PERSONALITY_TAGS -> profile.personalityTags.joinToString("、")
        RoleDraftKeys.PERSONALITY_TRAITS -> PersonalityTraits.text(profile.personalityTraits)
        RoleDraftKeys.RELATIONSHIP_MODE -> if (profile.relationshipMode.isBlank()) "" else {
            if (profile.isDynamicRelationship) RoleDraftKeys.RELATIONSHIP_DYNAMIC_TEXT else RoleDraftKeys.RELATIONSHIP_FIXED_TEXT
        }
        else -> RoleProfileField.byKey(key)?.let { profile.textOf(it) }.orEmpty()
    }

    fun with(key: String, value: String): RoleDraftData = when (key) {
        RoleDraftKeys.NAME -> copy(name = value)
        RoleDraftKeys.SIGNATURE -> copy(signature = value)
        RoleDraftKeys.SYSTEM_PROMPT -> copy(systemPrompt = value)
        RoleDraftKeys.GREETING -> copy(greeting = value)
        RoleDraftKeys.CALL_SELF -> copy(callSelf = value)
        RoleDraftKeys.CALL_USER -> copy(callUser = value)
        RoleDraftKeys.SPEAKING_STYLE -> copy(speakingStyle = value)
        RoleDraftKeys.REPLY_LENGTH -> copy(replyLength = value)
        RoleDraftKeys.BACKGROUND_STORY -> copy(backgroundStory = value)
        RoleDraftKeys.PERSONALITY_TAGS -> copy(profile = profile.copy(personalityTags = RoleDraftKeys.splitTags(value)))
        RoleDraftKeys.PERSONALITY_TRAITS -> copy(profile = profile.copy(personalityTraits = RoleDraftKeys.splitTraits(value)))
        RoleDraftKeys.RELATIONSHIP_MODE -> copy(profile = profile.copy(relationshipMode = RoleDraftKeys.normalizeRelationshipMode(value)))
        else -> RoleProfileField.byKey(key)?.let { field ->
            copy(profile = profile.with(field, value))
        } ?: this
    }
}

/** 模板应用到草稿前的冲突预览与合并（不直接写库，只在 ViewModel 中调用）。 */
object RoleTemplatePlan {
    /** 返回模板将写入且当前草稿已有不同内容的字段标签。 */
    fun conflictingLabels(current: RoleDraftData, templateFields: Map<String, String>): List<String> {
        val labelsByKey = current.fields().associate { it.key to it.label }
        return templateFields.mapNotNull { (key, value) ->
            if (value.isBlank()) return@mapNotNull null
            val existing = current.read(key).trim()
            if (existing.isNotEmpty() && existing != value.trim()) labelsByKey[key] ?: key else null
        }
    }

    /** 生成应用后的草稿；preserveExisting=true 时只填充当前为空的字段。 */
    fun apply(current: RoleDraftData, templateFields: Map<String, String>, preserveExisting: Boolean): RoleDraftData {
        var result = current
        templateFields.forEach { (key, value) ->
            if (value.isBlank()) return@forEach
            if (preserveExisting && result.read(key).trim().isNotEmpty()) return@forEach
            result = result.with(key, value)
        }
        return result
    }
}
