package com.aichat.app.domain.group

import com.aichat.app.domain.model.Friend

/**
 * 群聊发言规则（纯逻辑，便于单元测试）：
 * - 用户消息里用 `@昵称` 指定的话，只让被 @ 的成员按群成员顺序各回复一条；
 * - 被 @ 的昵称绑定到稳定的成员 id 后再解析，同名/长短名字不会互相误伤；
 * - 没有 @ 任何人（或 @ 的名字不存在）时，所有成员按群成员顺序各回复一条；
 * - 单次回复人数有上限（默认全员，可由群配置覆盖），防止成员很多时一轮调用过多模型。
 * - 无效的 @（如 `@路人甲`）不会触发全员付费请求：显式包含 `@` 却没有命中任何成员时按规则回退，
 *   但回退人数仍受上限约束，且调用方可在发送前展示本轮将调用的模型次数。
 */
object GroupReplyOrchestrator {

    const val DEFAULT_MAX_REPLY_PER_ROUND = 8
    const val MAX_REPLY_LIMIT = 20

    /**
     * 解析用户消息里 @ 到的成员，返回群成员顺序中的子集（不含重复）。
     * 昵称按「最长匹配优先」处理，避免「小艾」被「小艾同学」误匹配。
     * 为了稳定绑定，先把昵称解析成成员 id，后续只以 id 为准。
     */
    fun mentionedMembers(text: String, members: List<Friend>): List<Friend> {
        if (members.isEmpty()) return emptyList()
        val mentionedIds = LinkedHashSet<String>()
        val tokens = REGEX_MENTION.findAll(text).map { it.groupValues[1] }.toList()
        tokens.forEach { token ->
            // 最长昵称优先；同名成员无法靠文本区分时一并命中（仍绑定到各自的稳定 id）。
            val candidates = members.filter { token == it.name || token.startsWith(it.name) }
            val longest = candidates.maxOfOrNull { it.name.length } ?: return@forEach
            candidates.filter { it.name.length == longest }.forEach { mentionedIds += it.id }
        }
        return members.filter { it.id in mentionedIds }
    }

    /**
     * 本轮哪些成员发言，顺序与群成员顺序一致。
     * 有效 @ 时只让被 @ 的成员按群顺序发言；没有有效 @ 时回退到全员。
     * [maxReplyPerRound] 优先使用群配置，缺省为 [DEFAULT_MAX_REPLY_PER_ROUND]。
     */
    fun decideResponders(
        userText: String,
        members: List<Friend>,
        maxReplyPerRound: Int = DEFAULT_MAX_REPLY_PER_ROUND,
    ): List<Friend> {
        if (members.isEmpty()) return emptyList()
        val limit = maxReplyPerRound.coerceIn(1, MAX_REPLY_LIMIT)
        val mentioned = mentionedMembers(userText, members)
        val pool = if (mentioned.isNotEmpty()) mentioned else members
        return pool.take(limit)
    }

    /**
     * 拆分本轮推荐的回复队列：返回参与本轮发言的成员列表，并附带被上限裁掉的成员数。
     * 当前消息里存在 `@` 但没有任何成员命中时，返回空列表（不静默触发全员调用），
     * 调用方据此提示用户并允许「改为全员回复」。
     */
    fun planRound(
        userText: String,
        members: List<Friend>,
        maxReplyPerRound: Int? = null,
    ): GroupRoundPlan {
        if (members.isEmpty()) return GroupRoundPlan(emptyList(), 0, invalidMention = false)
        val limit = (maxReplyPerRound ?: DEFAULT_MAX_REPLY_PER_ROUND).coerceIn(1, MAX_REPLY_LIMIT)
        val mentioned = mentionedMembers(userText, members)
        val hasAtToken = REGEX_MENTION.containsMatchIn(userText)
        if (hasAtToken && mentioned.isEmpty()) {
            // 显式 @ 了一个不存在的人：不自动触发全员模型调用，交由用户确认。
            return GroupRoundPlan(emptyList(), 0, invalidMention = true)
        }
        val pool = if (mentioned.isNotEmpty()) mentioned else members
        val responders = pool.take(limit)
        return GroupRoundPlan(
            responders = responders,
            truncatedCount = (pool.size - responders.size).coerceAtLeast(0),
            invalidMention = false,
        )
    }

    /** 从用户消息里去掉 @昵称 前缀，返回纯粹的内容。 */
    fun stripMentions(text: String): String =
        REGEX_MENTION.replace(text) { "" }.trimStart('，', ',', '：', ':', ' ', '\u3000').trim().ifBlank { text.trim() }

    /** 当前消息是否包含任何 @ 标记。 */
    fun hasMentionSyntax(text: String): Boolean = REGEX_MENTION.containsMatchIn(text)

    /** 匹配 `@用户名`：用户名可含中文、字母、数字、下划线；以空格或标点结束。 */
    private val REGEX_MENTION = Regex("@([^@\\s,:，。!?！？]+)")
}

data class GroupRoundPlan(
    /** 按群成员顺序决定发言的成员。 */
    val responders: List<Friend>,
    /** 因本轮人数上限被裁掉的成员数（>0 时应提示用户）。 */
    val truncatedCount: Int,
    /** 消息里有 @ 但没有任何成员匹配（不自动触发全员调用）。 */
    val invalidMention: Boolean,
)
