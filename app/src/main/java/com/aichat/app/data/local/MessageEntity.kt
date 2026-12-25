package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [Index(value = ["threadId"])],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val threadId: String,
    val senderType: String,
    val senderFriendId: String?,
    val contentType: String = "TEXT",
    val content: String,
    val attachmentsJson: String? = null,
    val reasoningContent: String? = null,
    val status: String,
    val model: String? = null,
    val errorMessage: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val createdAt: Long,
    /** 触发这条回复的请求 id；终态写入时用它与状态做一次「只成功收尾一次」的原子更新。 */
    val requestId: String? = null,
    val updatedAt: Long = createdAt,
    /**
     * 消息分支/版本组：同一 replyGroupId 的消息互为变体（编辑旧消息或重新生成时新建变体而不是删除）。
     * 用户消息各自成组（replyGroupId = 自身 id）；AI 回复的 replyGroupId 指向它所回复的用户消息。
     */
    val replyGroupId: String? = null,
    val variantIndex: Int = 0,
    /** 同一 replyGroupId 下只有 activeVersion 对应的消息进入上下文与界面。 */
    val activeVersion: Boolean = true,
    /** 引用回复指向的消息 id（可选）。 */
    val quoteMessageId: String? = null,
)
