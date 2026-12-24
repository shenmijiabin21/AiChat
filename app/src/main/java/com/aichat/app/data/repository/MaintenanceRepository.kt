package com.aichat.app.data.repository

import com.aichat.app.data.local.MessageDao
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.MemorySource
import com.aichat.app.domain.prompt.MemoryParser
import com.aichat.app.domain.prompt.SummaryPlanner
import com.aichat.app.domain.prompt.TokenEstimator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 对话的自动维护：
 * - 标题生成：会话有若干条用户消息且首条较长时，自动生成短标题；
 * - 摘要：当历史接近上下文预算时，把较早消息压缩成摘要存到 Thread.summary；
 * - 记忆：把对话提炼成长期记忆（手动压缩 / 删除聊天记录前）。
 * 都使用好友绑定的模型；失败时静默跳过，不阻塞聊天。
 */
@Singleton
class MaintenanceRepository @Inject constructor(
    private val chatRepository: ChatRepository,
    private val messageDao: MessageDao,
    private val memoryRepository: MemoryRepository,
) {
    /** 同一时刻只允许一个维护任务（标题/摘要/压缩/记忆提炼）读写会话，避免与下一轮聊天交错。 */
    private val maintenanceMutex = Mutex()

    private suspend fun <T> serialized(block: suspend () -> T): T =
        maintenanceMutex.withLock { block() }

    /**
     * 一轮回复完成后的统一维护入口：在同一把锁内依次处理标题与摘要，
     * 避免两次独立调用之间被下一轮聊天插入。若标题已生成、摘要未达阈值，则不会发任何模型请求。
     */
    suspend fun afterReply(threadId: String) {
        serialized {
            runCatching { generateTitle(threadId) }
            val history = messageDao.listByThread(threadId)
                .filter { it.status == "COMPLETE" || it.status == "STOPPED" }
            val totalTokens = history.sumOf { TokenEstimator.estimate(it.content) }
            if (totalTokens >= SUMMARY_THRESHOLD_TOKENS && history.size > KEEP_RECENT_MESSAGES + 2) {
                val pending = pendingToCompress(threadId, history)
                if (pending.isNotEmpty()) summarizeMessages(threadId, pending)
            }
        }
    }

    private suspend fun generateTitle(threadId: String): String? {
        val thread = chatRepository.thread(threadId) ?: return null
        val friend = chatRepository.friend(threadId) ?: return null
        // 若标题已被改成非默认（好友名）的值，视为用户自定义/已生成，跳过。
        if (!thread.title.isNullOrBlank() && thread.title != friend.name) return null
        val userMessages = messageDao.listByThread(threadId).filter { it.senderType == "USER" && it.content.isNotBlank() }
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

    /** 手动压缩：把「游标之后、且不在最近 KEEP_RECENT_MESSAGES 条内」的消息压缩进摘要。 */
    suspend fun compressThread(threadId: String): String? = serialized {
        val history = messageDao.listByThread(threadId)
            .filter { it.status == "COMPLETE" || it.status == "STOPPED" }
        if (history.size <= KEEP_RECENT_MESSAGES) {
            return@serialized chatRepository.summary(threadId)?.takeIf { it.isNotBlank() }
        }
        val pending = pendingToCompress(threadId, history)
        if (pending.isEmpty()) return@serialized chatRepository.summary(threadId)?.takeIf { it.isNotBlank() }
        summarizeMessages(threadId, pending)
    }

    /** 待压缩的消息：压缩游标之后、且不在最近 KEEP_RECENT_MESSAGES 条内的部分。 */
    private suspend fun pendingToCompress(
        threadId: String,
        history: List<com.aichat.app.data.local.MessageEntity>,
    ): List<com.aichat.app.data.local.MessageEntity> {
        val cursorId = chatRepository.summaryCursor(threadId)
        return SummaryPlanner.pending(history, cursorId) { it.id }
    }

    /** 把给定消息列表压缩成摘要并存入线程，同时把压缩游标推进到最后一条被压缩消息。 */
    private suspend fun summarizeMessages(
        threadId: String,
        pending: List<com.aichat.app.data.local.MessageEntity>,
    ): String? {
        if (pending.isEmpty()) return null
        val friend = chatRepository.friend(threadId) ?: return null
        val ready = chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready ?: return null
        val existingSummary = chatRepository.summary(threadId)
        val transcript = pending.joinToString("\n") { entity ->
            val speaker = if (entity.senderType == "USER") "用户" else friend.name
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

    /**
     * 删除聊天记录前：把历史提炼成若干条长期记忆存到该好友名下。
     * 返回写入的记忆条数；没有历史或失败时返回 0。
     */
    suspend fun extractMemoriesFromThread(threadId: String, source: MemorySource): Int = serialized {
        val history = messageDao.listByThread(threadId)
            .filter { (it.status == "COMPLETE" || it.status == "STOPPED") && it.content.isNotBlank() }
        if (history.isEmpty()) return@serialized 0
        val friend = chatRepository.friend(threadId) ?: return@serialized 0
        val ready = chatRepository.resolveRuntime(friend) as? ChatRepository.RuntimeResolution.Ready ?: return@serialized 0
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
        val KEEP_RECENT_MESSAGES = SummaryPlanner.KEEP_RECENT_MESSAGES
        const val SUMMARY_THRESHOLD_TOKENS = 3000
        const val MAX_TRANSCRIPT_CHARS = 12_000
    }
}
