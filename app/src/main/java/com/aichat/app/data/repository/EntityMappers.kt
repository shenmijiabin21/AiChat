package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendEntity
import com.aichat.app.domain.model.Friend

/** 实体到领域模型的公共映射，供多个仓库复用，避免字段增减时各处漏改。 */
internal fun FriendEntity.toDomain() = Friend(
    id = id,
    name = name,
    avatar = avatar,
    signature = signature,
    status = status,
    systemPrompt = systemPrompt,
    greeting = greeting,
    temperature = temperature,
    topP = topP,
    maxTokens = maxTokens,
    providerId = providerId,
    model = model,
    isBuiltin = isBuiltin,
    createdAt = createdAt,
    updatedAt = updatedAt,
    callUser = callUser,
    callSelf = callSelf,
    speakingStyle = speakingStyle,
    replyLength = replyLength,
    backgroundStory = backgroundStory,
    ttsLanguage = ttsLanguage,
    ttsVoice = ttsVoice,
    ttsRate = ttsRate,
    autoRead = autoRead,
    templateId = templateId,
    profile = com.aichat.app.domain.role.RoleProfileCodec.decode(profileJson) ?: com.aichat.app.domain.role.RoleProfile(),
)
