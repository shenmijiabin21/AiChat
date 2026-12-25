package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "friends")
data class FriendEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatar: String,
    val signature: String,
    val status: String,
    val systemPrompt: String,
    val greeting: String,
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    val providerId: String? = null,
    val model: String? = null,
    val isBuiltin: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    /** 可视化人设字段（由 PromptBuilder 组合，下列留空则退回 systemPrompt）。 */
    val callUser: String? = null,
    val callSelf: String? = null,
    val speakingStyle: String? = null,
    val replyLength: String? = null,
    val backgroundStory: String? = null,
)
