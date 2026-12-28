package com.aichat.app.domain.prompt

import com.aichat.app.domain.model.Friend

/**
 * 好友可视化人设字段的组合（P1-03）：
 * 由界面提供的称呼、交流风格、回复长度、角色背景组合为系统提示；
 * 高级 System Prompt 仍保留并优先作为主体，可视化字段作为补充段落。
 */
object PersonaFields {

    val REPLY_LENGTH_OPTIONS = listOf("", "简洁（1-3 句）", "适中（3-6 句）", "详细（多段展开）")

    fun compose(friend: Friend): String {
        val parts = mutableListOf<String>()
        val callSelf = friend.callSelf?.trim().orEmpty()
        val callUser = friend.callUser?.trim().orEmpty()
        if (callUser.isNotEmpty() || callSelf.isNotEmpty()) {
            parts += buildString {
                append("【称呼】")
                if (callSelf.isNotEmpty()) append("你自称「$callSelf」。")
                if (callUser.isNotEmpty()) append("你称呼用户为「$callUser」。")
            }
        }
        friend.speakingStyle?.trim()?.takeIf { it.isNotEmpty() }?.let {
            parts += "【交流风格】$it"
        }
        friend.replyLength?.trim()?.takeIf { it.isNotEmpty() }?.let {
            parts += "【回复长度】$it"
        }
        friend.backgroundStory?.trim()?.takeIf { it.isNotEmpty() }?.let {
            parts += "【角色背景】$it"
        }
        com.aichat.app.domain.role.RoleProfilePrompt.compose(friend.profile)
            .takeIf { it.isNotBlank() }?.let { parts += it }
        return parts.joinToString("\n")
    }
}
