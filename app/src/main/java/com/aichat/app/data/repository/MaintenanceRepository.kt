package com.aichat.app.data.repository

import com.aichat.app.data.local.GroupMemberDao
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.MemorySource
import com.aichat.app.domain.model.MessageStatus
import com.aichat.app.domain.model.ThreadType
import com.aichat.app.domain.prompt.MemoryParser
import com.aichat.app.domain.prompt.SummaryPlanner
import com.aichat.app.domain.prompt.TokenEstimator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 对话的自动维护（与主聊天请求解耦，按会话串行，避免一个好友的维护阻塞所有好友）：
 * - 标题生成：会话有若干条用户消息且首条较长时自动生成短标题；
 * - 摘要：增量读取游标之后的较早完整消息压缩为摘要；游标失效或旧消息被编辑/删除时作废重建；
 * - 记忆：把对话提炼成长期记忆（手动压缩 / 删除聊天记录前）。
 * 都使用好友绑定的模型（群聊可配置专用摘要模型）；失败不影响主聊天。
 */
@Singleton
class MaintenanceRepository @Inject constructor(
    private val chatRepository: ChatRepository,
    private val messageDao: MessageDao,
    private val memoryRepository: MemoryRepository,
    private val groupMemberDao: GroupMemberDao,
) {
    /** 每个会话一把锁：同一会话的维护串行，不同会话可并行。 */
    private val locks = ConcurrentHashMap<String, Mutex>()

    private suspend fun <T> serialized(threadId: String, block: suspend () -> T): T =
        locks.getOrPut(threadId) { Mutex() }.withLock { block() }

    /**
     * 一轮回复完成后的统一维护入口：先标题、再增量摘要。
     * 标题已生成且摘要未达阈值时不会发起任何模型请求。
     */
    suspend fun afterReply(threadId: String) {
        serialized(threadId) {
            runCatching { generateTitle(threadId) }
            runCatching { autoSummarize(threadId) }
        }
    }

    private suspend fun generateTitle(threadId: String): String? {
        val thread = chatRepository.thread(threadId) ?: return null
        val friend = chatRepository.friend(threadId)
        // 群聊：标题为创建时设置/用户自定义，不自动覆盖。
        if (thread.type == ThreadType.GROUP) return null
        if (friend == null) return null
        // 若标题已被改成非默认（好友名）的值，视为用户自定义/已生成，跳过。
        if (!thread.title.isNullOrBlank() && thread.title != friend.name) return null
        val userMessages = messageDao.listRecentByThread(threadId, TITLE_SCAN_LIMIT)
            .filter { it.senderType == "USER" && it.content.isNotBlank() }
        if (userMessages.size < 2) return null
        val firstText = userMessages.first().content
        if (firstText.length <= TITLE_DIRECT_LENGTH) {
            chatRepository.setTitle(threadId, firstText.trim())
            return firstText.trim()
        }
        val ready = chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready ?: return null
        val generated = chatRepository.completeOnce(
            runtime = ready.runtime,
            model = ready.model,
            messages = listOf(
                ChatMessage.text(
                    ChatRole.USER,
                    "把下面这条消息概括成不超过 12 个字的聊天标题，只输出标题本身，不要引号和标点：\n$firstText",
                )
            ),
        ).getOrNull()?.trim()?.takeIf { it.isNotBlank() }?.take(24)
        // 模型调用失败时退化为截取首条用户消息，保证标题至少有一个可用的值。
        val title = generated ?: firstText.take(TITLE_DIRECT_LENGTH).trim().takeIf { it.isNotBlank() } ?: return null
        chatRepository.setTitle(threadId, title)
        return title
    }

    /**
     * 自动增量摘要：只在游标之后有足够新增有效历史时触发，不全表扫描；
     * 游标失效（旧消息被删/编辑重建）时作废旧摘要后重建。
     */
    private suspend fun autoSummarize(threadId: String) {
        val thread = chatRepository.thread(threadId) ?: return
        val cursor = thread.compressedUpToMessageId
        var existingSummary = thread.summary
        var pending = incrementalPending(threadId, cursor)
        if (pending == null) {
            // 游标不存在于历史中：旧摘要已失效，作废后从头重建。
            chatRepository.setSummaryWithCursor(threadId, "", null)
            existingSummary = null
            pending = incrementalPending(threadId, null) ?: return
        }
        if (pending.isEmpty()) return
        val charCount = pending.sumOf { it.content.length }
        val estimatedTokens = (charCount * 0.6).toInt()
        if (estimatedTokens < SUMMARY_THRESHOLD_TOKENS) return
        summarizeMessages(threadId, pending, existingSummary)
    }

    /** 手动压缩：把「游标之后、且不在最近 KEEP_RECENT_MESSAGES 条内」的增量消息压缩进摘要。 */
    suspend fun compressThread(threadId: String): String? = serialized(threadId) {
        val thread = chatRepository.thread(threadId) ?: return@serialized null
        val cursor = thread.compressedUpToMessageId
        val pending = incrementalPending(threadId, cursor)
        if (pending == null) {
            chatRepository.setSummaryWithCursor(threadId, "", null)
            val rebuilt = incrementalPending(threadId, null)
            if (rebuilt.isNullOrEmpty()) return@serialized null
            return@serialized summarizeMessages(threadId, rebuilt, null)
        }
        if (pending.isEmpty()) return@serialized thread.summary?.takeIf { it.isNotBlank() }
        summarizeMessages(threadId, pending, thread.summary)
    }

    /**
     * 游标之后、可压缩的较早完整消息（保留最近 KEEP_RECENT_MESSAGES 条原文）。
     * 游标不在历史中时返回 null，表示游标失效需要重建。
     */
    private suspend fun incrementalPending(threadId: String, cursorId: String?): List<MessageEntity>? {
        val afterCursor = messageDao.listUncompressedComplete(threadId, cursorId)
        if (cursorId != null) {
            val allIds = messageDao.listCompleteByThread(threadId).map { it.id }
            if (!SummaryPlanner.isCursorValid(allIds, cursorId) { it }) return null
        }
        val older = afterCursor.dropLast(SummaryPlanner.KEEP_RECENT_MESSAGES)
        return if (older.size < SummaryPlanner.MIN_BATCH) emptyList() else older
    }

    /** 把给定消息列表压缩成摘要并存入线程，同时把压缩游标推进到最后一条被压缩消息。 */
    private suspend fun summarizeMessages(
        threadId: String,
        pending: List<MessageEntity>,
        existingSummary: String?,
    ): String? {
        if (pending.isEmpty()) return null
        val ready = resolveMaintenanceRuntime(threadId) ?: return null
        val friendsById = speakerNames(threadId)
        val transcript = pending.joinToString("\n") { entity ->
            val speaker = when (entity.senderType) {
                "USER" -> "用户"
                else -> friendsById[entity.senderFriendId] ?: "成员"
            }
            "$speaker：${entity.content.take(400)}"
        }
        val prompt = buildString {
            if (!existingSummary.isNullOrBlank()) {
                append("已有摘要：\n").append(existingSummary).append("\n\n")
            }
            append("把以下对话压缩成简洁的要点摘要（保留关键事实、约定和用户偏好），不超过 200 字：\n")
            append(transcript)
        }
        val summary = chatRepository.completeOnce(
            runtime = ready.runtime,
            model = ready.model,
            messages = listOf(ChatMessage.text(ChatRole.USER, prompt)),
        ).getOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: return null
        chatRepository.setSummaryWithCursor(threadId, summary, pending.last().id)
        return summary
    }

    /** 维护任务的模型来源：群聊可配置专用摘要模型，否则退回好友模型/首个可用渠道。 */
    private suspend fun resolveMaintenanceRuntime(threadId: String): ChatRepository.RuntimeResolution.Ready? {
        val thread = chatRepository.thread(threadId) ?: return null
        if (thread.type == ThreadType.GROUP) {
            chatRepository.resolveRuntime(thread.summaryProviderId, thread.summaryModel)?.let { return it }
            val firstMember = groupMemberDao.listByThread(threadId).firstOrNull() ?: return null
            val member = chatRepository.friendById(firstMember.friendId) ?: return null
            return chatRepository.resolveRuntime(member) as? ChatRepository.RuntimeResolution.Ready
        }
        val friend = chatRepository.friend(threadId) ?: return null
        return chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready
    }

    private suspend fun speakerNames(threadId: String): Map<String, String> {
        val thread = chatRepository.thread(threadId) ?: return emptyMap()
        return if (thread.type == ThreadType.GROUP) {
            groupMemberDao.listByThread(threadId).mapNotNull { member ->
                chatRepository.friendById(member.friendId)?.let { it.id to it.name }
            }.toMap()
        } else {
            chatRepository.friend(threadId)?.let { mapOf(it.id to it.name) } ?: emptyMap()
        }
    }

    /**
     * 删除聊天记录前：把历史提炼成若干条长期记忆存到该好友名下。
     * 返回写入的记忆条数；失败时返回 0，调用方负责明确报告失败。
     */
    suspend fun extractMemoriesFromThread(threadId: String, source: MemorySource): Int = serialized(threadId) {
        val history = messageDao.listCompleteByThread(threadId).filter { it.content.isNotBlank() }
        if (history.isEmpty()) return@serialized 0
        val friend = chatRepository.friend(threadId) ?: return@serialized 0
        val ready = chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready
            ?: return@serialized 0
        val transcript = history.joinToString("\n") { entity ->
            val speaker = if (entity.senderType == "USER") "用户" else friend.name
            "$speaker：${entity.content.take(400)}"
        }
        val prompt = buildString {
            append("请从下面的对话中提炼关于用户的事实性长期记忆（例如：身份/偏好/约定/重要事件）。")
            append("每条一句话，最多 6 条，每条以「- 」开头，只输出列表，没有可提炼的就输出「无」。\n\n")
            append(transcript.take(MAX_TRANSCRIPT_CHARS))
        }
        val raw = chatRepository.completeOnce(
            runtime = ready.runtime,
            model = ready.model,
            messages = listOf(ChatMessage.text(ChatRole.USER, prompt)),
        ).getOrNull() ?: return@serialized 0
        val memories = MemoryParser.parse(raw)
        if (memories.isEmpty()) return@serialized 0
        memoryRepository.addAll(friend.id, memories, source)
        memories.size
    }

    private companion object {
        const val TITLE_DIRECT_LENGTH = 20
        const val TITLE_SCAN_LIMIT = 200
        const val SUMMARY_THRESHOLD_TOKENS = 3000
        const val MAX_TRANSCRIPT_CHARS = 12_000
    }
}
