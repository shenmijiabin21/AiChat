package com.aichat.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class MessageSearchRow(
    val id: String,
    val threadId: String,
    val senderType: String,
    val senderFriendId: String?,
    val content: String,
    val status: String,
    val createdAt: Long,
    val snippet: String,
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE threadId = :threadId ORDER BY createdAt ASC, rowid ASC")
    fun observeByThread(threadId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY createdAt ASC, rowid ASC")
    suspend fun listAll(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE threadId = :threadId ORDER BY createdAt ASC, rowid ASC")
    suspend fun listByThread(threadId: String): List<MessageEntity>

    /** 分页读取会话消息（从最新往旧取 [limit] 条且 rowid <= beforeRowid），返回时按时间升序。 */
    @Query(
        "SELECT * FROM (" +
            "SELECT *, rowid AS _rid FROM messages WHERE threadId = :threadId AND (:beforeRowid IS NULL OR rowid < :beforeRowid) " +
            "ORDER BY createdAt DESC, rowid DESC LIMIT :limit" +
            ") ORDER BY createdAt ASC, _rid ASC"
    )
    suspend fun listPageBefore(threadId: String, beforeRowid: Long?, limit: Int): List<MessageEntity>

    /** 只取指定线程最近的 [limit] 条消息，按时间升序返回；用于上下文组装，避免长会话全量读取。 */
    @Query(
        "SELECT * FROM (" +
            "SELECT *, rowid AS _rid FROM messages WHERE threadId = :threadId " +
            "ORDER BY createdAt DESC, _rid DESC LIMIT :limit" +
            ") ORDER BY createdAt ASC, _rid ASC"
    )
    suspend fun listRecentByThread(threadId: String, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun findById(id: String): MessageEntity?

    @Query("SELECT COUNT(*) FROM messages WHERE id = :id AND threadId = :threadId")
    suspend fun existsInThread(id: String, threadId: String): Int

    @Query("SELECT rowid FROM messages WHERE id = :id")
    suspend fun rowIdOf(id: String): Long?

    /** 同一 replyGroupId 的全部版本，按 variantIndex 升序。 */
    @Query("SELECT * FROM messages WHERE replyGroupId = :groupId ORDER BY variantIndex ASC, createdAt ASC, rowid ASC")
    suspend fun listGroup(groupId: String): List<MessageEntity>

    /** 同一回复组内某一发送者类型的版本（用户消息版本组 或 AI 回复版本组）。 */
    @Query("SELECT * FROM messages WHERE replyGroupId = :groupId AND senderType = :senderType ORDER BY variantIndex ASC, createdAt ASC, rowid ASC")
    suspend fun listGroupBySender(groupId: String, senderType: String): List<MessageEntity>

    /** 同一回复组内某一发送者 + 发言成员的版本：群聊里各成员的回复各自成组，互不顶替。 */
    @Query(
        "SELECT * FROM messages WHERE replyGroupId = :groupId AND senderType = :senderType " +
            "AND COALESCE(senderFriendId, '') = COALESCE(:senderFriendId, '') " +
            "ORDER BY variantIndex ASC, createdAt ASC, rowid ASC"
    )
    suspend fun listGroupBySenderAndFriend(groupId: String, senderType: String, senderFriendId: String?): List<MessageEntity>

    /**
     * 消息版本切换：只在同一回复组、同一发送者类型、同一发言成员内生效，
     * 保证用户消息与 AI 回复各自只有一个 activeVersion，群聊不同成员互不影响。
     */
    @Query(
        "UPDATE messages SET activeVersion = CASE WHEN id = :activeId THEN 1 ELSE 0 END " +
            "WHERE replyGroupId = :groupId AND senderType = (SELECT senderType FROM messages WHERE id = :activeId) " +
            "AND COALESCE(senderFriendId, '') = (SELECT COALESCE(senderFriendId, '') FROM messages WHERE id = :activeId)"
    )
    suspend fun setActiveVariant(groupId: String, activeId: String)

    @Query("UPDATE messages SET variantIndex = :index WHERE id = :id")
    suspend fun setVariantIndex(id: String, index: Int)

    /** 消息是否位于压缩游标覆盖范围内（含游标本身）；游标不存在时返回 0。 */
    @Query(
        "SELECT CASE WHEN " +
            "(SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId) IS NULL THEN 0 " +
            "WHEN (SELECT rowid FROM messages WHERE id = :messageId) IS NULL THEN 0 " +
            "WHEN (SELECT rowid FROM messages WHERE id = :messageId) <= " +
            "(SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId) THEN 1 ELSE 0 END"
    )
    suspend fun isInCompressedRange(threadId: String, messageId: String, cursorId: String?): Int

    /** 有序 LIMIT 1 查询最后一条消息，用于重建会话预览，避免全量读取。 */
    @Query(
        "SELECT * FROM messages WHERE threadId = :threadId " +
            "ORDER BY createdAt DESC, rowid DESC LIMIT 1"
    )
    suspend fun lastByThread(threadId: String): MessageEntity?

    @Query(
        "SELECT * FROM messages WHERE threadId = :threadId AND status <> 'STREAMING' " +
            "ORDER BY createdAt DESC, rowid DESC LIMIT 1"
    )
    suspend fun lastSettledByThread(threadId: String): MessageEntity?

    /** 压缩游标之后的消息（不含游标本身），按时间升序；不存在游标时返回该线程全部消息。 */
    @Query(
        "SELECT * FROM messages WHERE threadId = :threadId AND (" +
            "(SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId) IS NULL " +
            "OR rowid > (SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId)" +
            ") ORDER BY createdAt ASC, rowid ASC"
    )
    suspend fun listAfterCursor(threadId: String, cursorId: String?): List<MessageEntity>

    /** 游标之后、且排除最近 [keepRecent] 条后的较早有效消息；用于增量摘要，避免全表扫描。只取活跃版本。 */
    @Query(
        "SELECT * FROM messages WHERE threadId = :threadId AND status = 'COMPLETE' AND activeVersion = 1 AND (" +
            "(SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId) IS NULL " +
            "OR rowid > (SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId)" +
            ") ORDER BY createdAt ASC, rowid ASC"
    )
    suspend fun listUncompressedComplete(threadId: String, cursorId: String?): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE threadId = :threadId AND status = 'COMPLETE' AND activeVersion = 1 ORDER BY createdAt ASC, rowid ASC")
    suspend fun listCompleteByThread(threadId: String): List<MessageEntity>

    /** 游标之后有效消息的 Token 粗略和（按字符长度近似），用于增量摘要阈值判断。 */
    @Query(
        "SELECT COALESCE(SUM(LENGTH(content)), 0) FROM messages WHERE threadId = :threadId AND status = 'COMPLETE' AND (" +
            "(SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId) IS NULL " +
            "OR rowid > (SELECT rowid FROM messages WHERE id = :cursorId AND threadId = :threadId)" +
            ")"
    )
    suspend fun uncompressedCharCount(threadId: String, cursorId: String?): Int

    /**
     * 终态写入：只有当前仍为 STREAMING 且 requestId 匹配时才更新，保证每次请求「只成功进入一次终态」；
     * 返回受影响行数（0 表示已被收尾或 requestId 不匹配，调用方不应重复处理）。
     */
    @Query(
        "UPDATE messages SET content = :content, reasoningContent = :reasoning, status = :status, " +
            "errorMessage = :errorMessage, promptTokens = :promptTokens, completionTokens = :completionTokens, " +
            "updatedAt = :updatedAt WHERE id = :id AND status = 'STREAMING' AND " +
            "(:requestId IS NULL OR requestId = :requestId)"
    )
    suspend fun settleIfStreaming(
        id: String,
        requestId: String?,
        content: String,
        reasoning: String?,
        status: String,
        errorMessage: String?,
        promptTokens: Int?,
        completionTokens: Int?,
        updatedAt: Long,
    ): Int

    /** 进程启动恢复：把遗留的 STREAMING 回复标记为 INTERRUPTED，避免永久转圈。 */
    @Query(
        "UPDATE messages SET status = 'INTERRUPTED', updatedAt = :now, " +
            "errorMessage = COALESCE(errorMessage, '应用已退出，生成被中断') WHERE status = 'STREAMING'"
    )
    suspend fun markStreamingInterrupted(now: Long): Int

    /** 流式检查点：只更新进行中回复的内容与时间，不改终态；进程被杀后恢复时可保留已生成内容。 */
    @Query("UPDATE messages SET content = :content, reasoningContent = :reasoning, updatedAt = :updatedAt WHERE id = :id AND status = 'STREAMING'")
    suspend fun updateStreamingCheckpoint(id: String, content: String, reasoning: String?, updatedAt: Long): Int

    /** 完成终态后清理已提取卡片代码块的正文（只改内容与更新时间，不改变状态）。 */
    @Query("UPDATE messages SET content = :content, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateContent(id: String, content: String, updatedAt: Long): Int

    @Query("SELECT * FROM messages WHERE threadId = :threadId AND status = 'STREAMING'")
    suspend fun listStreaming(threadId: String): List<MessageEntity>

    /**
     * 消息级全文搜索（参数化 LIKE，覆盖正文与推理内容），按时间倒序分页。
     * 仅返回当前活跃版本（activeVersion = 1）的消息，避免同一回复的旧版本干扰结果。
     */
    @Query(
        "SELECT id, threadId, senderType, senderFriendId, content, status, createdAt, " +
            "substr(content, MAX(1, instr(lower(content), lower(:query)) - 30), 120) AS snippet " +
            "FROM messages WHERE activeVersion = 1 AND status <> 'STREAMING' AND " +
            "(:threadId IS NULL OR threadId = :threadId) AND " +
            "(:fromTime IS NULL OR createdAt >= :fromTime) AND " +
            "(:toTime IS NULL OR createdAt <= :toTime) AND " +
            "(content LIKE '%' || :escaped || '%' ESCAPE '\\' OR COALESCE(reasoningContent, '') LIKE '%' || :escaped || '%' ESCAPE '\\') " +
            "ORDER BY createdAt DESC LIMIT :limit OFFSET :offset"
    )
    suspend fun search(
        query: String,
        escaped: String,
        threadId: String?,
        fromTime: Long?,
        toTime: Long?,
        limit: Int,
        offset: Int,
    ): List<MessageSearchRow>

    /** 搜索命中总数（用于分页与是否还有更多）。 */
    @Query(
        "SELECT COUNT(*) FROM messages WHERE activeVersion = 1 AND status <> 'STREAMING' AND " +
            "(:threadId IS NULL OR threadId = :threadId) AND " +
            "(:fromTime IS NULL OR createdAt >= :fromTime) AND " +
            "(:toTime IS NULL OR createdAt <= :toTime) AND " +
            "(content LIKE '%' || :escaped || '%' ESCAPE '\\' OR COALESCE(reasoningContent, '') LIKE '%' || :escaped || '%' ESCAPE '\\')"
    )
    suspend fun searchCount(
        escaped: String,
        threadId: String?,
        fromTime: Long?,
        toTime: Long?,
    ): Int

    @Upsert
    suspend fun upsert(entity: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM messages WHERE threadId = :threadId")
    suspend fun deleteByThread(threadId: String)
}
