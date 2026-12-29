package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendEntity
import com.aichat.app.domain.role.RoleProfile
import com.aichat.app.domain.role.RoleProfileCodec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 单个好友配置导出格式：只含角色设定与参数，不含 API Key、聊天记录与记忆。 */
@Serializable
data class FriendConfigExport(
    val schemaVersion: Int = FriendConfigCodec.CURRENT_SCHEMA_VERSION,
    val name: String,
    val avatar: String = "🙂",
    val signature: String = "",
    val status: String = "online",
    val systemPrompt: String = "",
    val greeting: String = "",
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    val model: String? = null,
    val callUser: String? = null,
    val callSelf: String? = null,
    val speakingStyle: String? = null,
    val replyLength: String? = null,
    val backgroundStory: String? = null,
    val ttsLanguage: String? = null,
    val ttsVoice: String? = null,
    val ttsRate: Float? = null,
    val autoRead: Boolean = false,
    /** 角色模板来源；仅用于显示来源，不约束能力。 */
    val templateId: String? = null,
    /** 好友启用的能力 ID 集合（只含开关，不含心情/学习/待办等私密业务数据）；旧配置包为 null。 */
    val capabilities: List<String>? = null,
    /** 角色扩展资料（v0.7.0 / schemaVersion 3）；旧配置包为 null。 */
    val profile: RoleProfile? = null,
    /** 3D 形象引用（schemaVersion 4）：仅导出引用名，素材本身不随配置包分发；旧配置包为 null。 */
    val roleModelRef: String? = null,
) {
    companion object {
        fun fromEntity(entity: FriendEntity): FriendConfigExport = FriendConfigExport(
            name = entity.name,
            avatar = entity.avatar,
            signature = entity.signature,
            status = entity.status,
            systemPrompt = entity.systemPrompt,
            greeting = entity.greeting,
            temperature = entity.temperature,
            topP = entity.topP,
            maxTokens = entity.maxTokens,
            model = entity.model,
            callUser = entity.callUser,
            callSelf = entity.callSelf,
            speakingStyle = entity.speakingStyle,
            replyLength = entity.replyLength,
            backgroundStory = entity.backgroundStory,
            ttsLanguage = entity.ttsLanguage,
            ttsVoice = entity.ttsVoice,
            ttsRate = entity.ttsRate,
            autoRead = entity.autoRead,
            templateId = entity.templateId,
            profile = RoleProfileCodec.decode(entity.profileJson)?.takeUnless { it.isBlank },
        )
    }
}

object FriendConfigCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(dto: FriendConfigExport): String = json.encodeToString(dto)

    /** 解析好友配置；格式不合法或版本过新时返回 null。 */
    fun decode(raw: String): FriendConfigExport? = runCatching {
        json.decodeFromString<FriendConfigExport>(raw)
    }.getOrNull()?.takeIf { it.schemaVersion <= CURRENT_SCHEMA_VERSION && it.name.isNotBlank() }

    internal const val CURRENT_SCHEMA_VERSION = 4
}
