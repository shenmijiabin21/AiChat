package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index

/**
 * 单个好友的能力启用状态与配置（v0.5.0 / Room v9）。
 * 没有记录的好友按旧版默认（聊天 + 长期记忆）处理，升级不会为既有好友自动开启新能力。
 */
@Entity(
    tableName = "friend_capabilities",
    primaryKeys = ["friendId", "capabilityId"],
    indices = [Index(value = ["friendId"])],
)
data class FriendCapabilityEntity(
    val friendId: String,
    val capabilityId: String,
    val enabled: Boolean,
    val configVersion: Int = 1,
    val configJson: String? = null,
    val updatedAt: Long,
)
