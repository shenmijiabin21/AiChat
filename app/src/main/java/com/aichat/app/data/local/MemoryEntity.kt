package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "memories",
    indices = [Index(value = ["friendId"])],
)
data class MemoryEntity(
    @PrimaryKey val id: String,
    val friendId: String,
    val content: String,
    val source: String,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    /** 重要度 1–5，数值越大越优先被召回。 */
    val importance: Int = 3,
    /** 最近一次被注入上下文的时间；用于「最近使用」加权。 */
    val lastUsedAt: Long? = null,
    val useCount: Int = 0,
    /** 作用域：friend = 好友独立记忆；global = 全局记忆（所有好友共享）。 */
    val scope: String = "friend",
)
