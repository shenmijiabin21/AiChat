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
    /** 角色专属声音：TTS 语言标签（如 zh-CN / en-US），null 表示跟随系统默认。 */
    val ttsLanguage: String? = null,
    /** TTS 音色设置：null 表示系统默认；可存系统 Voice 名称或音色标签。 */
    val ttsVoice: String? = null,
    /** TTS 语速倍率（0.5–2.0），null 表示系统默认。 */
    val ttsRate: Float? = null,
    /** 收到该好友的回复后是否自动朗读。 */
    val autoRead: Boolean = false,
    /** 创建该好友时使用的角色模板 id（如 companion/tutor/steward）；仅用于显示来源，不约束能力。 */
    val templateId: String? = null,
    /** 角色扩展资料（RoleProfile JSON，v0.7.0）：为空时沿用旧人设字段。 */
    val profileJson: String? = null,
)
