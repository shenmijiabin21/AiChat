package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "threads",
    indices = [Index(value = ["friendId"])],
)
data class ThreadEntity(
    @PrimaryKey val id: String,
    val type: String,
    val friendId: String?,
    val title: String?,
    val lastMessagePreview: String?,
    val lastMessageAt: Long,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val unreadCount: Int = 0,
    val summary: String? = null,
    /** 摘要已覆盖到的最后一条消息 id；null 表示尚未压缩过。 */
    val compressedUpToMessageId: String? = null,
    val createdAt: Long,
    /** 群聊专用摘要模型（渠道 id + 模型名）；为空时退回群成员/好友的模型。 */
    val summaryProviderId: String? = null,
    val summaryModel: String? = null,
    /** PRIMARY（好友主私聊）/ TOPIC（独立话题）/ GROUP。 */
    val kind: String = "PRIMARY",
    /** 话题所属的好友主会话 id；PRIMARY 与 GROUP 为 null。 */
    val parentThreadId: String? = null,
    val archived: Boolean = false,
    /** 话题可共享好友记忆（好友全局记忆 + 独立记忆），默认 true。 */
    val shareMemories: Boolean = true,
    /** 输入草稿（按 threadId 保存）。 */
    val draft: String? = null,
    /** 独立聊天背景引用（"backgrounds/<文件名>"）；null 表示跟随全局。 */
    val backgroundRef: String? = null,
    /** 独立强调色（ARGB 整数）；null 表示跟随全局。 */
    val accentColor: Int? = null,
    val updatedAt: Long = createdAt,
    /** 群聊本轮最多回复人数（模型调用预算）；null 使用默认值。 */
    val maxReplyPerRound: Int? = null,
    /** 是否把历史消息中的图片附带给模型；默认 false，避免重复上传历史图片。 */
    val includeHistoryImages: Boolean = false,
)
