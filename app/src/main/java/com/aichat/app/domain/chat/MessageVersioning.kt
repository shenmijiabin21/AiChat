package com.aichat.app.domain.chat

import com.aichat.app.data.local.MessageEntity

/**
 * 消息版本/分支纯逻辑：
 * - 用户消息各自成组（replyGroupId = 自身 id），同组的用户消息互为「编辑版本」；
 * - AI 回复的 replyGroupId 指向它所回复的用户消息，同组的 AI 回复互为「重新生成版本」；
 * - 用户版本组与 AI 版本组按 senderType 独立：每一侧同时只有一个 activeVersion；
 * - 只有 activeVersion 的版本进入上下文与界面主视图；用户可通过左右切换版本。
 */
object MessageVersioning {

    /** 新用户消息的组 id。 */
    fun groupIdForUserMessage(messageId: String): String = messageId

    /**
     * 界面/切换用的版本组键：组 id + 发送者类型 + 发言成员。
     * 私聊里同组同一好友的回复互为变体；群聊里不同成员在同一用户消息下的回复必须各自成组，
     * 否则一个成员的回复会把其他成员的回复顶成非活跃版本。
     */
    fun variantKey(message: MessageEntity): String =
        "${message.replyGroupId ?: message.id}:${message.senderType}:${message.senderFriendId.orEmpty()}"

    /** 计算给定版本组中下一个变体序号。 */
    fun nextVariantIndex(group: List<MessageEntity>): Int =
        if (group.isEmpty()) 0 else (group.maxOf { it.variantIndex }) + 1

    /**
     * 从消息序列中挑出用于展示与上下文的活跃序列：
     * - 按（replyGroupId, senderType）分组，每组只保留 activeVersion 的那条；
     * - 若某组没有活跃版本（数据异常），回退到该组 variantIndex 最小的一条。
     */
    fun activeMessages(messages: List<MessageEntity>): List<MessageEntity> {
        val groups = messages.groupBy { variantKey(it) }
        val keepIds = HashSet<String>()
        groups.values.forEach { group ->
            val active = group.filter { it.activeVersion }
            if (active.isNotEmpty()) {
                active.forEach { keepIds += it.id }
            } else {
                group.minByOrNull { it.variantIndex }?.let { keepIds += it.id }
            }
        }
        return messages.filter { it.id in keepIds }
    }

    /**
     * 把变体纳入上下文时的最终内容：
     * - ERROR / INTERRUPTED 排除；STOPPED 默认排除（显式继续时纳入）；
     * - 空内容排除（避免把失败的占位当作一轮对话）。
     */
    fun isUsableInContext(message: MessageEntity, includeStopped: Boolean): Boolean {
        if (!message.activeVersion) return false
        if (message.content.isBlank()) return false
        return when (message.status) {
            "COMPLETE" -> true
            "STOPPED" -> includeStopped
            else -> false
        }
    }

    /**
     * 切换版本时的相邻目标：direction = -1 上一个，+1 下一个；越界返回 null。
     * 顺序按 variantIndex 升序。
     */
    fun neighborVariant(group: List<MessageEntity>, currentId: String, direction: Int): MessageEntity? {
        if (group.isEmpty()) return null
        val sorted = group.sortedBy { it.variantIndex }
        val index = sorted.indexOfFirst { it.id == currentId }
        if (index < 0) return null
        val target = index + direction
        return sorted.getOrNull(target)
    }
}
