package com.aichat.app.domain.prompt

import com.aichat.app.domain.model.Friend
import com.aichat.app.domain.role.RoleProfilePrompt
import com.aichat.app.domain.role.RoleProfileSections

/**
 * 好友可视化人设字段的组合（P1-03 / P6-01 分段）：
 * 由界面提供的称呼、交流风格、回复长度、角色背景组合为系统提示；
 * 高级 System Prompt 仍保留并优先作为主体，可视化字段作为补充段落。
 *
 * [composeSections] 把扩展资料按用途拆分（表达 / 性格 / 背景），
 * 供 [ContextBuilder] 与 [GroupPromptBuilder] 在预算不足时按优先级取舍；
 * [compose] 保持原有整段输出（顺序：称呼 → 交流风格 → 回复长度 → 角色背景 → 扩展资料），供旧调用与预览使用。
 */
object PersonaFields {

    val REPLY_LENGTH_OPTIONS = listOf("", "简洁（1-3 句）", "适中（3-6 句）", "详细（多段展开）")

    data class Sections(
        val identity: String,
        val expression: String,
        val personality: String,
        val background: String,
    )

    fun composeSections(friend: Friend): Sections {
        val identityParts = mutableListOf<String>()
        val expressionParts = mutableListOf<String>()
        val backgroundParts = mutableListOf<String>()

        val callSelf = friend.callSelf?.trim().orEmpty()
        val callUser = friend.callUser?.trim().orEmpty()
        if (callUser.isNotEmpty() || callSelf.isNotEmpty()) {
            expressionParts += buildString {
                append("【称呼】")
                if (callSelf.isNotEmpty()) append("你自称「$callSelf」。")
                if (callUser.isNotEmpty()) append("你称呼用户为「$callUser」。")
            }
        }
        friend.speakingStyle?.trim()?.takeIf { it.isNotEmpty() }?.let {
            expressionParts += "【交流风格】$it"
        }
        friend.replyLength?.trim()?.takeIf { it.isNotEmpty() }?.let {
            expressionParts += "【回复长度】$it"
        }
        friend.backgroundStory?.trim()?.takeIf { it.isNotEmpty() }?.let {
            backgroundParts += "【角色背景】$it"
        }
        val profile: RoleProfileSections = RoleProfilePrompt.composeSections(friend.profile)
        if (profile.identity.isNotBlank()) identityParts += profile.identity
        if (profile.expression.isNotBlank()) expressionParts += profile.expression
        if (profile.background.isNotBlank()) backgroundParts += profile.background
        return Sections(
            identity = identityParts.joinToString("\n"),
            expression = expressionParts.joinToString("\n"),
            personality = profile.personality,
            background = backgroundParts.joinToString("\n"),
        )
    }

    fun compose(friend: Friend): String {
        val sections = composeSections(friend)
        return listOf(sections.identity, sections.expression, sections.personality, sections.background)
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }
}
