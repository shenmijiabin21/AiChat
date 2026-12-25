package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 消息下方的结构化互动卡片（v0.5.0 / Room v9），随 messageId（含消息版本/分支）持久化。
 * payload 只保存通过校验的窄 JSON；状态由客户端本地动作更新，模型无法自行写入。
 */
@Entity(
    tableName = "message_cards",
    indices = [Index(value = ["messageId"]), Index(value = ["threadId"])],
)
data class MessageCardEntity(
    @PrimaryKey val cardId: String,
    val messageId: String,
    val threadId: String,
    val ownerFriendId: String?,
    val type: String,
    val schemaVersion: Int = 1,
    val payloadJson: String,
    val state: String = "PENDING",
    val resultJson: String? = null,
    val businessRef: String? = null,
    val sourceActionId: String? = null,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
)

/** 卡片动作幂等回执：同一 actionId 只执行一次；备份恢复后也不会自动重放历史动作。 */
@Entity(
    tableName = "card_action_receipts",
    indices = [Index(value = ["cardId"])],
)
data class CardActionReceiptEntity(
    @PrimaryKey val actionId: String,
    val cardId: String,
    val actionType: String,
    val status: String,
    val businessRef: String? = null,
    val createdAt: Long,
)
