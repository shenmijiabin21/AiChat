package com.aichat.app.domain.group

import com.aichat.app.domain.model.Friend

/**
 * 群聊发言规则（纯逻辑，便于单元测试）：
 * - 用户消息里用 `@昵称` 指定的话，只让被 @ 的成员按群成员顺序各回复一条；
 * - 没有 @ 任何人（或 @ 的名字不存在）时，所有成员按群成员顺序各回复一条；
 * - 单次回复人数有上限（默认全员），防止成员很多时一轮调用过多模型。
 */
object GroupReplyOrchestrator {

    const val DEFAULT_MAX_REPLY_PER_ROUND = 8

    /**
     * 解析用户消息里 @ 到的成员，返回群成员顺序中的子集（不含重复）。
     * 昵称按「最长匹配优先」处理，避免「小艾」被「小艾同学」误匹配。
     */
    fun mentionedMembers(text: String, members: List<Friend>): List<Friend> {
        if (members.isEmpty()) return emptyList()
        val sortedByLength = members.sortedByDescending { it.name.length }
        val mentionedIds = LinkedHashSet<String>()
        val tokens = REGEX_MENTION.findAll(text).map { it.groupValues[1] }.toList()
        tokens.forEach { token ->
            val matched = sortedByLength.firstOrNull { it.name == token || token.startsWith(it.name) }
            if (matched != null) mentionedIds += matched.id
        }
        // 也兼容「@昵称」后没有空格的写法：昵称直接出现在 @ 后面即可（上面的 startsWith 已覆盖）。
        return members.filter { it.id in mentionedIds }
    }

    /**
     * 决定本轮哪些成员发言，顺序与群成员顺序一致。
     * 没有有效 @ 时返回所有成员（最多 [maxReplyPerRound] 个）。
     */
    fun decideResponders(
        userText: String,
        members: List<Friend>,
        maxReplyPerRound: Int = DEFAULT_MAX_REPLY_PER_ROUND,
    ): List<Friend> {
        if (members.isEmpty()) return emptyList()
        val mentioned = mentionedMembers(userText, members)
        val pool = if (mentioned.isNotEmpty()) mentioned else members
        return pool.take(maxReplyPerRound.coerceAtLeast(1))
    }

    /**
     * 从用户消息里去掉 @昵称 前缀，返回纯粹的内容。
     * 仅用于展示层面的「对谁说」；模型看到的消息会带发言者标签。
     */
    fun stripMentions(text: String): String =
        REGEX_MENTION.replace(text) { "" }.trimStart('，', ',', '：', ':', ' ', '\u3000').trim().ifBlank { text.trim() }

    /** 匹配 `@用户名`：用户名可含中文、字母、数字、下划线；以空格或标点结束。 */
    private val REGEX_MENTION = Regex("@([^@\\s,:，。!?！？]+)")
}
