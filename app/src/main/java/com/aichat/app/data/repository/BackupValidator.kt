package com.aichat.app.data.repository

import com.aichat.app.data.attachment.AttachmentRefs
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.background.BackgroundRefs
import com.aichat.app.data.local.BackupFile

/** 备份内容超出限制或引用不完整时给出的明确错误。 */
sealed interface BackupValidation {
    data class Valid(val file: BackupFile, val warnings: List<String>) : BackupValidation
    data class Invalid(val message: String) : BackupValidation
}

/**
 * 导入前的解析校验（纯逻辑、便于单元测试）：
 * - 版本兼容检查；
 * - 数量与单条内容大小限制，防止异常/恶意备份拖垮数据库；
 * - 重复 id 处理（保留后出现者并给出提示）；
 * - 引用完整性（消息/成员/记忆引用不存在的会话或好友时跳过并报告）。
 */
object BackupValidator {

    const val MAX_FILE_CHARS = 64_000_000
    const val MAX_FRIENDS = 500
    const val MAX_THREADS = 2_000
    const val MAX_MESSAGES = 500_000
    const val MAX_PROVIDERS = 100
    const val MAX_MEMORIES = 50_000
    const val MAX_GROUP_MEMBERS = 50_000
    const val MAX_MODEL_CONFIGS = 20_000
    const val MAX_CAPABILITIES = 50_000
    const val MAX_MESSAGE_CARDS = 100_000
    const val MAX_ROLE_RECORDS = 100_000
    const val MAX_ROLE_FIELD_CHARS = 20_000
    const val MAX_MESSAGE_CHARS = 2_000_000
    const val MAX_FIELD_CHARS = 200_000

    fun validate(file: BackupFile, rawLength: Int? = null): BackupValidation {
        if (file.schemaVersion < 1) return BackupValidation.Invalid("备份版本无效（v${file.schemaVersion}）")
        if (file.schemaVersion > BackupFile.SCHEMA_VERSION) {
            return BackupValidation.Invalid("备份版本过新（v${file.schemaVersion}），请升级应用后再导入")
        }
        if (rawLength != null && rawLength > MAX_FILE_CHARS) {
            return BackupValidation.Invalid("备份文件过大（${rawLength / 1024 / 1024} MB），超过上限")
        }
        checkLimit("好友", file.friends.size, MAX_FRIENDS)?.let { return BackupValidation.Invalid(it) }
        checkLimit("会话", file.threads.size, MAX_THREADS)?.let { return BackupValidation.Invalid(it) }
        checkLimit("消息", file.messages.size, MAX_MESSAGES)?.let { return BackupValidation.Invalid(it) }
        checkLimit("渠道", file.providers.size, MAX_PROVIDERS)?.let { return BackupValidation.Invalid(it) }
        checkLimit("记忆", file.memories.size, MAX_MEMORIES)?.let { return BackupValidation.Invalid(it) }
        checkLimit("群成员", file.groupMembers.size, MAX_GROUP_MEMBERS)?.let { return BackupValidation.Invalid(it) }
        checkLimit("模型配置", file.modelConfigs.size, MAX_MODEL_CONFIGS)?.let { return BackupValidation.Invalid(it) }
        checkLimit("能力配置", file.friendCapabilities.size, MAX_CAPABILITIES)?.let { return BackupValidation.Invalid(it) }
        checkLimit("互动卡片", file.messageCards.size, MAX_MESSAGE_CARDS)?.let { return BackupValidation.Invalid(it) }
        listOf(
            "心情记录" to file.moodEntries.size,
            "重要事件" to file.importantEvents.size,
            "学习主题" to file.studyTopics.size,
            "答题记录" to file.studyAttempts.size,
            "待办" to file.todoItems.size,
            "提醒" to file.reminders.size,
            "规划方案" to file.plans.size,
            "3D 模型绑定" to file.friendModels.size,
        ).forEach { (label, count) ->
            checkLimit(label, count, MAX_ROLE_RECORDS)?.let { return BackupValidation.Invalid(it) }
        }

        val warnings = mutableListOf<String>()

        val friendIds = file.friends.map { it.id }.toSet()
        if (friendIds.any { it.isBlank() }) return BackupValidation.Invalid("备份中存在空 id 的好友")
        val threadIds = file.threads.map { it.id }.toSet()
        if (threadIds.any { it.isBlank() }) return BackupValidation.Invalid("备份中存在空 id 的会话")

        val duplicateFriends = file.friends.size - friendIds.size
        val duplicateThreads = file.threads.size - threadIds.size
        val duplicateMessages = file.messages.size - file.messages.map { it.id }.toSet().size
        if (duplicateFriends > 0) warnings += "好友重复 $duplicateFriends 条，保留后出现的一条"
        if (duplicateThreads > 0) warnings += "会话重复 $duplicateThreads 条，保留后出现的一条"
        if (duplicateMessages > 0) warnings += "消息重复 $duplicateMessages 条，保留后出现的一条"

        // 字段与载荷大小限制。
        file.friends.firstOrNull { it.name.length > MAX_FIELD_CHARS || it.systemPrompt.length > MAX_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("好友「${it.name.take(20)}」内容超出大小限制") }
        file.friends.firstOrNull { friend ->
            friend.profile?.let { com.aichat.app.domain.role.RoleProfileCodec.exceedsLimit(it) } == true
        }?.let { return BackupValidation.Invalid("好友「${it.name.take(20)}」的角色资料超出大小限制") }
        file.messages.firstOrNull { it.content.length > MAX_MESSAGE_CHARS || (it.reasoningContent?.length ?: 0) > MAX_MESSAGE_CHARS }
            ?.let { return BackupValidation.Invalid("消息 ${it.id.take(12)} 内容超出单条大小限制") }
        file.memories.firstOrNull { it.content.length > MAX_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("记忆内容超出大小限制") }
        file.messageCards.firstOrNull { it.payloadJson.length > MAX_FIELD_CHARS || (it.resultJson?.length ?: 0) > MAX_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("卡片 ${it.cardId.take(12)} 内容超出大小限制") }
        file.moodEntries.firstOrNull { it.mood.length > MAX_ROLE_FIELD_CHARS || (it.note?.length ?: 0) > MAX_ROLE_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("心情记录内容超出大小限制") }
        file.importantEvents.firstOrNull {
            it.title.length > MAX_ROLE_FIELD_CHARS || it.detail.length > MAX_ROLE_FIELD_CHARS ||
                (it.outcome?.length ?: 0) > MAX_ROLE_FIELD_CHARS
        }?.let { return BackupValidation.Invalid("重要事件内容超出大小限制") }
        file.plans.firstOrNull {
            it.title.length > MAX_ROLE_FIELD_CHARS || it.constraints.length > MAX_ROLE_FIELD_CHARS ||
                it.content.length > MAX_ROLE_FIELD_CHARS * 2 || (it.history?.length ?: 0) > MAX_ROLE_FIELD_CHARS
        }?.let { return BackupValidation.Invalid("规划方案内容超出大小限制") }
        file.studyAttempts.firstOrNull { it.question.length > MAX_ROLE_FIELD_CHARS || it.userAnswer.length > MAX_ROLE_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("答题记录内容超出大小限制") }
        file.todoItems.firstOrNull { it.title.length > MAX_ROLE_FIELD_CHARS || it.notes.length > MAX_ROLE_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("待办内容超出大小限制") }
        file.reminders.firstOrNull { it.title.length > MAX_ROLE_FIELD_CHARS || it.note.length > MAX_ROLE_FIELD_CHARS }
            ?.let { return BackupValidation.Invalid("提醒内容超出大小限制") }

        // 引用完整性：孤儿数据跳过而不是写入。
        val orphanMessages = file.messages.count { it.threadId !in threadIds }
        if (orphanMessages > 0) warnings += "跳过 $orphanMessages 条指向不存在会话的消息"
        val orphanMembers = file.groupMembers.count { it.threadId !in threadIds || it.friendId !in friendIds }
        if (orphanMembers > 0) warnings += "跳过 $orphanMembers 条无效群成员关系"
        val orphanMemories = file.memories.count { it.friendId !in friendIds }
        if (orphanMemories > 0) warnings += "跳过 $orphanMemories 条指向不存在好友的记忆"
        val orphanCapabilities = file.friendCapabilities.count { it.friendId !in friendIds }
        if (orphanCapabilities > 0) warnings += "跳过 $orphanCapabilities 条指向不存在好友的能力配置"
        val messageIds = file.messages.map { it.id }.toSet()
        val orphanCards = file.messageCards.count { it.messageId !in messageIds || it.threadId !in threadIds }
        if (orphanCards > 0) warnings += "跳过 $orphanCards 张指向不存在消息的卡片"
        val orphanRoleRecords = file.moodEntries.count { it.ownerFriendId !in friendIds } +
            file.importantEvents.count { it.ownerFriendId !in friendIds } +
            file.studyTopics.count { it.ownerFriendId !in friendIds } +
            file.studyAttempts.count { it.ownerFriendId !in friendIds } +
            file.todoItems.count { it.ownerFriendId !in friendIds } +
            file.reminders.count { it.ownerFriendId !in friendIds } +
            file.plans.count { it.ownerFriendId !in friendIds }
        if (orphanRoleRecords > 0) warnings += "跳过 $orphanRoleRecords 条指向不存在好友的角色记录"
        val orphanGroupMemberThreads = file.groupMembers.map { it.threadId }.toSet() - threadIds
        if (orphanGroupMemberThreads.isNotEmpty()) warnings += "跳过 ${orphanGroupMemberThreads.size} 个无效群成员引用"
        // 没有模型引用、只有内置穿搭的记录（v10）是合法的；只拒绝指向不存在好友或非法模型引用的条目。
        val orphanModels = file.friendModels.count {
            it.friendId !in friendIds ||
                (it.modelRef != null && !com.aichat.app.data.rolemodel.RoleModelRefs.isRef(it.modelRef))
        }
        if (orphanModels > 0) warnings += "跳过 $orphanModels 个无效或指向不存在好友的 3D 形象绑定"

        // 摘要游标必须指向真实消息，否则导入时清空摘要。
        val cursorThreads = file.threads.count { thread ->
            val cursor = thread.compressedUpToMessageId ?: return@count false
            file.messages.none { it.id == cursor && it.threadId == thread.id }
        }
        if (cursorThreads > 0) warnings += "$cursorThreads 个会话的摘要游标失效，已作废旧摘要"

        return BackupValidation.Valid(file, warnings)
    }

    private fun checkLimit(label: String, count: Int, limit: Int): String? =
        if (count > limit) "备份中${label}数量（$count）超过上限 $limit" else null

    /** 校验媒体文件相对路径：只接受 avatars/<文件名>、backgrounds/<文件名>、attachments/<文件名> 或 role_models/<文件名>.vrm，防止路径穿越。 */
    fun isSafeMediaPath(path: String): Boolean =
        AvatarRefs.isImageRef(path) || BackgroundRefs.isImageRef(path) || AttachmentRefs.isAttachmentRef(path) ||
            com.aichat.app.data.rolemodel.RoleModelRefs.isRef(path)
}
