package com.aichat.app.ui.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aichat.app.domain.role.PersonalityTraits
import com.aichat.app.domain.role.RoleDraftData
import com.aichat.app.domain.role.RoleDraftKeys
import com.aichat.app.domain.role.RoleProfile
import com.aichat.app.domain.role.RoleProfileField
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass
import com.aichat.app.ui.theme.glassTextFieldColors

/** 分组内字段提示（占位说明）。 */
private val FIELD_PLACEHOLDERS = mapOf(
    RoleProfileField.AGE to "如：25 岁 / 永远 17 岁 / 300 岁",
    RoleProfileField.BIRTHDAY to "如：3 月 14 日 / 星历 882 年",
    RoleProfileField.GENDER to "如：女 / 男 / 无性别",
    RoleProfileField.SPECIES to "如：人类 / 精灵 / 仿生人 / 猫妖",
    RoleProfileField.OCCUPATION to "如：独立插画师 / 魔法学院学生",
    RoleProfileField.HEIGHT to "如：168cm",
    RoleProfileField.HAIRSTYLE to "发色、长度、发型",
    RoleProfileField.CLOTHING to "常穿的衣着或配饰",
    RoleProfileField.APPEARANCE_FEATURES to "显著的细节：眉眼、痣、伤疤、耳朵等",
    RoleProfileField.APPEARANCE_DESCRIPTION to "整体形象的自由描述",
    RoleProfileField.WORLD_ERA to "如：当代 / 近未来 / 架空古代",
    RoleProfileField.WORLD_LOCATION to "城市、地区或虚构地点",
    RoleProfileField.LIVING_ENVIRONMENT to "居住环境与周边氛围",
    RoleProfileField.WORLD_RULES to "这个世界的特殊规则、魔法/科技水平",
    RoleProfileField.KNOWLEDGE_BOUNDARY to "角色知道什么、不知道什么（避免超纲信息）",
    RoleProfileField.STRENGTHS to "明显的优点",
    RoleProfileField.WEAKNESSES to "缺点与小毛病",
    RoleProfileField.VALUES to "看重什么、为什么",
    RoleProfileField.PRINCIPLES to "处事底线与原则",
    RoleProfileField.SITUATIONAL_BEHAVIOR to "如：对生人慢热，熟悉后很活泼；写作业时会变得很严格",
    RoleProfileField.ORIGIN to "出身与家庭背景起点",
    RoleProfileField.UPBRINGING to "成长过程中的关键经历",
    RoleProfileField.FAMILY to "家庭成员及关系",
    RoleProfileField.IMPORTANT_PEOPLE to "对角色重要的人",
    RoleProfileField.WORK_STUDY_EXPERIENCE to "职业、学业或长期训练经历",
    RoleProfileField.LIFE_TURNING_POINT to "改变了角色人生的事",
    RoleProfileField.INTERESTS to "爱好、习惯、喜欢做的事",
    RoleProfileField.LIKES_DISLIKES to "喜欢什么，讨厌什么",
    RoleProfileField.SPECIALTIES to "擅长领域（仅描述，不代表设备权限）",
    RoleProfileField.CARES_ABOUT to "很在意的事情、敏感点",
    RoleProfileField.INITIAL_RELATIONSHIP to "如：朋友 / 旅伴 / 师徒 / 恋人 / 邻居",
    RoleProfileField.ACQUAINTANCE_STORY to "你们怎么认识的",
    RoleProfileField.RELATIONSHIP_BOUNDARIES to "相处时希望避免的话题或行为",
    RoleProfileField.LANGUAGE to "如：中文为主，偶尔夹杂日语",
    RoleProfileField.CATCHPHRASES to "偶尔会说的口头禅，不要每条消息都重复",
    RoleProfileField.EXPRESSIONS to "常用表情、语气词或标点习惯",
    RoleProfileField.EXAMPLE_DIALOGUES to "示例对话（只说明表达风格，不会逐字照搬）",
    RoleProfileField.DAILY_ROUTINE to "作息时间与日常安排",
    RoleProfileField.FREQUENT_PLACES to "常去的地方",
    RoleProfileField.FAMILY_AND_FRIENDS to "家人、朋友的简要介绍",
    RoleProfileField.RECENT_WORRIES to "最近在烦恼什么",
    RoleProfileField.SHORT_TERM_PLANS to "近期打算",
    RoleProfileField.LONG_TERM_DREAMS to "长期梦想",
    RoleProfileField.PROACTIVE_TENDENCY to "主动还是被动，何时会主动找你",
    RoleProfileField.REPLY_PACING to "回复节奏：快、慢、长短交替等",
    RoleProfileField.FREE_DESCRIPTION to "完整设定原文（保留不改写）",
    RoleProfileField.SPECIAL_REQUIREMENTS to "希望角色遵守的特殊要求",
    RoleProfileField.BEHAVIOR_BOUNDARIES to "不希望角色做的事",
)

@Composable
fun RoleGroupCard(
    group: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    filledCount: Int,
    profile: RoleProfile,
    onProfileFieldChange: (RoleProfileField, String) -> Unit,
    onRelationshipModeChange: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onTraitChange: (String, Int) -> Unit,
) {
    val style = LocalGlassStyle.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(20.dp), elevation = 3.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(group, style = MaterialTheme.typography.titleMedium, color = style.textPrimary, modifier = Modifier.weight(1f))
            if (filledCount > 0) {
                Text("已填 $filledCount 项", style = MaterialTheme.typography.labelSmall, color = style.accent)
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.Close else Icons.Filled.Add,
                contentDescription = if (expanded) "收起" else "展开",
                tint = style.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (!expanded) return@Column
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (group) {
                "核心性格" -> {
                    PersonalityTagsEditor(profile.personalityTags, onAddTag, onRemoveTag)
                    PersonalityTraitsEditor(profile.personalityTraits, onTraitChange)
                    ProfileField(profile, RoleProfileField.STRENGTHS, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.WEAKNESSES, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.VALUES, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.PRINCIPLES, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.SITUATIONAL_BEHAVIOR, onProfileFieldChange)
                }
                "双方关系" -> {
                    ProfileField(profile, RoleProfileField.INITIAL_RELATIONSHIP, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.ACQUAINTANCE_STORY, onProfileFieldChange)
                    RelationshipModeSelector(profile.isDynamicRelationship, onRelationshipModeChange)
                    ProfileField(profile, RoleProfileField.RELATIONSHIP_BOUNDARIES, onProfileFieldChange)
                }
                "表达习惯" -> {
                    ProfileField(profile, RoleProfileField.LANGUAGE, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.CATCHPHRASES, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.EXPRESSIONS, onProfileFieldChange)
                    ProfileField(profile, RoleProfileField.EXAMPLE_DIALOGUES, onProfileFieldChange, minLines = 2)
                }
                else -> {
                    RoleProfileField.entries.filter { it.group == group }.forEach { field ->
                        ProfileField(profile, field, onProfileFieldChange)
                    }
                }
            }
        }
    }
}

/** 分组已填字段数（仅文本字段；性格标签和倾向额外各算 1 项）。 */
fun filledCountForGroup(profile: RoleProfile, group: String): Int {
    var count = RoleProfileField.entries.count { it.group == group && profile.textOf(it).isNotBlank() }
    if (group == "核心性格") {
        if (profile.personalityTags.isNotEmpty()) count++
        if (PersonalityTraits.normalize(profile.personalityTraits).isNotEmpty()) count++
    }
    return count
}

@Composable
fun ProfileField(
    profile: RoleProfile,
    field: RoleProfileField,
    onChange: (RoleProfileField, String) -> Unit,
    minLines: Int = 1,
) {
    val long = field in LONG_TEXT_FIELDS
    val text = profile.textOf(field)
    val value = when (field) {
        RoleProfileField.RELATIONSHIP_BOUNDARIES -> text
        else -> text
    }
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(field, it) },
        label = { Text(field.label) },
        placeholder = { Text(FIELD_PLACEHOLDERS[field].orEmpty()) },
        minLines = if (long) (minLines.coerceAtLeast(2)) else 1,
        maxLines = if (long) 6 else 1,
        singleLine = !long,
        modifier = Modifier.fillMaxWidth(),
        colors = glassTextFieldColors(),
    )
}

private val LONG_TEXT_FIELDS = setOf(
    RoleProfileField.SITUATIONAL_BEHAVIOR,
    RoleProfileField.WORLD_RULES,
    RoleProfileField.KNOWLEDGE_BOUNDARY,
    RoleProfileField.ACQUAINTANCE_STORY,
    RoleProfileField.EXAMPLE_DIALOGUES,
    RoleProfileField.LIFE_TURNING_POINT,
    RoleProfileField.SPECIAL_REQUIREMENTS,
    RoleProfileField.BEHAVIOR_BOUNDARIES,
    RoleProfileField.FREE_DESCRIPTION,
)

@Composable
fun PersonalityTagsEditor(tags: List<String>, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    val style = LocalGlassStyle.current
    var input by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("性格标签", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("如：慢热、爱吐槽、毒舌但心软") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = glassTextFieldColors(),
            )
            OutlinedButton(onClick = {
                val value = input.trim()
                if (value.isNotEmpty()) {
                    onAdd(value)
                    input = ""
                }
            }, enabled = input.isNotBlank()) { Text("添加") }
        }
        if (tags.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tags.forEach { tag ->
                    FilterChip(
                        selected = true,
                        onClick = { onRemove(tag) },
                        label = { Text(tag) },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "移除$tag", modifier = Modifier.size(14.dp)) },
                    )
                }
            }
        }
    }
}

@Composable
fun PersonalityTraitsEditor(traits: Map<String, Int>, onChange: (String, Int) -> Unit) {
    val style = LocalGlassStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("性格倾向（可留空）", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
        Text(
            "滑块越靠向哪一侧越偏；明确写下的情境描述优先于倾向生效。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
        )
        PersonalityTraits.dimensions.forEach { dim ->
            val current = traits[dim.id] ?: 0
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dim.left, style = MaterialTheme.typography.labelMedium, color = style.textPrimary, modifier = Modifier.width(42.dp))
                    Slider(
                        value = current.toFloat(),
                        onValueChange = { onChange(dim.id, it.toInt()) },
                        valueRange = PersonalityTraits.MIN.toFloat()..PersonalityTraits.MAX.toFloat(),
                        steps = 3,
                        modifier = Modifier.weight(1f),
                    )
                    Text(dim.right, style = MaterialTheme.typography.labelMedium, color = style.textPrimary, modifier = Modifier.width(42.dp))
                }
                Text(
                    PersonalityTraits.label(dim, current),
                    style = MaterialTheme.typography.labelSmall,
                    color = style.textSecondary,
                )
            }
        }
    }
}

@Composable
fun RelationshipModeSelector(dynamic: Boolean, onChange: (String) -> Unit) {
    val style = LocalGlassStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("关系模式", style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !dynamic,
                onClick = { onChange(RoleProfile.RELATIONSHIP_FIXED) },
                label = { Text("固定关系") },
            )
            FilterChip(
                selected = dynamic,
                onClick = { onChange(RoleProfile.RELATIONSHIP_DYNAMIC) },
                label = { Text("动态发展") },
            )
        }
        Text(
            if (dynamic) "从初始关系出发，可随相处自然变化；变化逻辑将在后续版本生效。" else "保持初始关系定位，不主动升级或改变关系。",
            style = MaterialTheme.typography.labelSmall,
            color = style.textSecondary,
        )
    }
}

/** 文本字段的单行差异展示（用于 AI 建议与模板预览）。 */
@Composable
fun DiffBlock(label: String, original: String, proposed: String) {
    val style = LocalGlassStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = style.accent, fontWeight = FontWeight.SemiBold)
        if (original.isNotBlank()) {
            Text(
                text = "原内容：$original",
                style = MaterialTheme.typography.bodySmall,
                color = style.textSecondary,
                maxLines = 4,
            )
        } else {
            Text("原内容：（空）", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
        }
        Text(
            text = "建议：$proposed",
            style = MaterialTheme.typography.bodySmall,
            color = style.textPrimary,
            maxLines = 8,
        )
    }
}

/** 读取 RoleDraftData 中某个 key 的文本（预览/差异使用）。 */
fun RoleDraftData.textOfKey(key: String): String = read(key)

/** 让长文本字段在预览中以完整段落展示。 */
@Composable
fun PreviewField(label: String, value: String) {
    val style = LocalGlassStyle.current
    if (value.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = style.textPrimary)
    }
}

@Composable
fun PreviewCard(title: String, content: @Composable () -> Unit) {
    val style = LocalGlassStyle.current
    Column(
        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), elevation = 4.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
        content()
    }
}

/** 小型段落标题（表单分组间使用）。 */
@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = LocalGlassStyle.current.textPrimary)
}

/** 数字键盘选项。 */
val DecimalKeyboard = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
