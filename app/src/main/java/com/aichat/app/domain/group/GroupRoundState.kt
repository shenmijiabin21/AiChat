package com.aichat.app.domain.group

/**
 * 群聊一轮回复的执行状态（纯逻辑，便于单测与 UI 展示）：
 * - 每个成员在本轮有独立状态：待回答 / 回答中 / 已完成 / 失败 / 跳过；
 * - 支持跳过失败成员、单独重试某个失败成员，而不必重跑整轮；
 * - 汇总各成员的模型用量，缺失时标为未知（不估算成真实用量）。
 */
enum class GroupMemberReplyStatus { PENDING, STREAMING, COMPLETED, FAILED, SKIPPED }

data class GroupMemberRoundState(
    val friendId: String,
    val status: GroupMemberReplyStatus = GroupMemberReplyStatus.PENDING,
    /** 该成员在本轮回复消息上的请求 id；单独重试时使用新的 requestId，但属于同一轮。 */
    val requestId: String? = null,
    /** 对应的消息 id（用于展示状态与重试）。 */
    val messageId: String? = null,
    val errorMessage: String? = null,
    val model: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
) {
    val hasUsage: Boolean get() = promptTokens != null || completionTokens != null
}

data class GroupRoundSummary(
    val roundId: String,
    val userMessageId: String?,
    val members: List<GroupMemberRoundState>,
) {
    val pendingCount: Int get() = members.count { it.status == GroupMemberReplyStatus.PENDING }
    val streamingCount: Int get() = members.count { it.status == GroupMemberReplyStatus.STREAMING }
    val completedCount: Int get() = members.count { it.status == GroupMemberReplyStatus.COMPLETED }
    val failedCount: Int get() = members.count { it.status == GroupMemberReplyStatus.FAILED }
    val skippedCount: Int get() = members.count { it.status == GroupMemberReplyStatus.SKIPPED }

    val totalPromptTokens: Int get() = members.sumOf { it.promptTokens ?: 0 }
    val totalCompletionTokens: Int get() = members.sumOf { it.completionTokens ?: 0 }
    /** 至少有一个成员真实报告了 usage 才可展示用量；否则显示「未知」。 */
    val hasAnyUsage: Boolean get() = members.any { it.hasUsage }
}

/** 单轮状态机：只做纯内存状态迁移，具体持久化与网络由上层负责。 */
object GroupRoundTracker {

    fun start(roundId: String, userMessageId: String?, responderIds: List<String>): GroupRoundSummary =
        GroupRoundSummary(
            roundId = roundId,
            userMessageId = userMessageId,
            members = responderIds.map { GroupMemberRoundState(friendId = it, status = GroupMemberReplyStatus.PENDING) },
        )

    fun markStreaming(
        summary: GroupRoundSummary,
        friendId: String,
        messageId: String?,
        model: String?,
    ): GroupRoundSummary = update(summary, friendId) {
        it.copy(status = GroupMemberReplyStatus.STREAMING, messageId = messageId ?: it.messageId, model = model ?: it.model, errorMessage = null)
    }

    fun markCompleted(
        summary: GroupRoundSummary,
        friendId: String,
        messageId: String? = null,
        model: String? = null,
        promptTokens: Int? = null,
        completionTokens: Int? = null,
    ): GroupRoundSummary = update(summary, friendId) {
        it.copy(
            status = GroupMemberReplyStatus.COMPLETED,
            messageId = messageId ?: it.messageId,
            model = model ?: it.model,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            errorMessage = null,
        )
    }

    fun markFailed(summary: GroupRoundSummary, friendId: String, error: String, messageId: String? = null): GroupRoundSummary =
        update(summary, friendId) { it.copy(status = GroupMemberReplyStatus.FAILED, errorMessage = error, messageId = messageId ?: it.messageId) }

    fun markSkipped(summary: GroupRoundSummary, friendId: String): GroupRoundSummary =
        update(summary, friendId) { it.copy(status = GroupMemberReplyStatus.SKIPPED, errorMessage = null) }

    /** 单个失败成员重试前重置为待回答并记录新的 requestId；未失败/未跳过的成员不可单独重试。 */
    fun prepareRetry(summary: GroupRoundSummary, friendId: String, requestId: String): GroupRoundSummary = update(summary, friendId) {
        if (it.status == GroupMemberReplyStatus.FAILED || it.status == GroupMemberReplyStatus.SKIPPED) {
            it.copy(status = GroupMemberReplyStatus.PENDING, requestId = requestId, errorMessage = null)
        } else it
    }

    fun canRetry(summary: GroupRoundSummary, friendId: String): Boolean {
        val member = summary.members.firstOrNull { it.friendId == friendId } ?: return false
        return member.status == GroupMemberReplyStatus.FAILED || member.status == GroupMemberReplyStatus.SKIPPED
    }

    private fun update(
        summary: GroupRoundSummary,
        friendId: String,
        transform: (GroupMemberRoundState) -> GroupMemberRoundState,
    ): GroupRoundSummary = summary.copy(
        members = summary.members.map { if (it.friendId == friendId) transform(it) else it }
    )
}
