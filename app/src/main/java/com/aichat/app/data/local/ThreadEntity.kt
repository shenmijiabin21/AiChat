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
)
