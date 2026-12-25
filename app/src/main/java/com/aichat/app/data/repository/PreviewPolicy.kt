package com.aichat.app.data.repository

import com.aichat.app.data.local.MessageEntity

/**
 * 会话列表预览与未读的纯逻辑判定，便于单元测试：
 * - 有效预览取最后一条「有内容且不是空错误占位」的消息；
 * - 其他会话收到有效 AI 回复时增加未读；当前会话前台可见则清零；
 * - 空错误占位（ERROR/INTERRUPTED 且无内容）不覆盖已有有效预览。
 */
object PreviewPolicy {

    const val PREVIEW_LENGTH = 60

    fun previewOf(message: MessageEntity): String? {
        val text = message.content.trim()
        if (text.isEmpty()) return null
        return text.take(PREVIEW_LENGTH)
    }

    /** 这条消息完成/停止/失败后，是否应作为会话列表的最新预览。 */
    fun isEffectivePreview(message: MessageEntity): Boolean = previewOf(message) != null

    /** 这条 AI 回复是否需要给对方会话加未读。 */
    fun shouldIncrementUnread(
        message: MessageEntity,
        isThreadVisibleInForeground: Boolean,
    ): Boolean {
        if (isThreadVisibleInForeground) return false
        if (message.senderType != "FRIEND") return false
        val status = message.status
        if (status != "COMPLETE" && status != "STOPPED") return false
        return previewOf(message) != null
    }

    /** 会话列表排序与预览展示：没有有效消息时回退到空串（界面显示「还没有消息」）。 */
    fun previewTextOrEmpty(message: MessageEntity?): String =
        message?.let(::previewOf) ?: ""
}
