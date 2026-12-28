package com.aichat.app.data.repository

import com.aichat.app.data.local.ImportantEventDao
import com.aichat.app.data.local.ImportantEventEntity
import com.aichat.app.data.local.MoodEntryDao
import com.aichat.app.data.local.MoodEntryEntity
import com.aichat.app.domain.model.GreetingPrompts
import com.aichat.app.domain.model.EventFollowUp
import com.aichat.app.domain.model.ImportantEvent
import com.aichat.app.domain.model.MoodEntry
import com.aichat.app.domain.role.ReminderTime
import com.aichat.app.domain.role.RoleConfigCodec
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 贴心朋友数据（v0.6.0 / P4）：
 * - 心情日记：只记录用户自己选择的内容，按日期查看/修改/删除，私密仅归属该好友；
 * - 重要事件：用户确认后保存，默认 shareable=false 不进入上下文，可逐条开启；
 * - 问候提示：用户自行设置的本地文本，只用于填输入框，不自动发消息、不调用模型。
 * 能力关闭时不删除记录，也不影响普通聊天。
 */
@Singleton
class CompanionRepository @Inject constructor(
    private val moodDao: MoodEntryDao,
    private val eventDao: ImportantEventDao,
    private val capabilityRepository: RoleCapabilityRepository,
) {
    fun observeMoods(friendId: String): Flow<List<MoodEntry>> =
        moodDao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    fun observeEvents(friendId: String): Flow<List<ImportantEvent>> =
        eventDao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    suspend fun listMoods(friendId: String): List<MoodEntry> = moodDao.listByFriend(friendId).map { it.toDomain() }

    suspend fun listEvents(friendId: String): List<ImportantEvent> = eventDao.listByFriend(friendId).map { it.toDomain() }

    /** 保存一条用户确认的心情（返回新记录）；重复点击由调用方 actionId 幂等保护。 */
    suspend fun recordMood(
        friendId: String,
        mood: String,
        note: String? = null,
        entryDate: Long? = null,
        now: Long = System.currentTimeMillis(),
        sourceMessageId: String? = null,
    ): MoodEntry {
        val cleanMood = mood.trim().take(40)
        val entity = MoodEntryEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            mood = cleanMood,
            note = note?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
            entryDate = ReminderTime.startOfDay(entryDate ?: now),
            createdAt = now,
            updatedAt = now,
            sourceMessageId = sourceMessageId,
        )
        moodDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun updateMood(id: String, mood: String, note: String?, now: Long = System.currentTimeMillis()) {
        val existing = moodDao.findById(id) ?: return
        moodDao.update(
            existing.copy(
                mood = mood.trim().take(40).ifEmpty { existing.mood },
                note = note?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                updatedAt = now,
            )
        )
    }

    suspend fun deleteMood(id: String) = moodDao.delete(id)

    /** 删除该好友的全部心情记录（用户显式确认后调用）。 */
    suspend fun deleteAllMoods(friendId: String) = moodDao.deleteByFriend(friendId)

    /** 保存用户确认的重要事件；shareable 默认 false。 */
    suspend fun saveEvent(
        friendId: String,
        title: String,
        detail: String = "",
        shareable: Boolean = false,
        now: Long = System.currentTimeMillis(),
        sourceMessageId: String? = null,
        occurredAt: Long? = null,
    ): ImportantEvent {
        val entity = ImportantEventEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            title = title.trim().take(80),
            detail = detail.trim().take(1000),
            shareable = shareable,
            createdAt = now,
            updatedAt = now,
            sourceMessageId = sourceMessageId,
            occurredAt = occurredAt?.takeIf { it > 0 } ?: now,
        )
        eventDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun setEventShareable(id: String, shareable: Boolean, now: Long = System.currentTimeMillis()) {
        eventDao.setShareable(id, shareable, now)
    }

    /** 记录事件后续结果并更新跟进状态（已解决 / 稍后再聊 / 不再提起 / 待跟进）。 */
    suspend fun updateEventOutcome(
        id: String,
        outcome: String?,
        followUp: String,
        now: Long = System.currentTimeMillis(),
    ) {
        val cleanOutcome = outcome?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
        eventDao.setOutcome(id, cleanOutcome, EventFollowUp.normalize(followUp), now)
    }

    /** 标记该事件已被问过结果（避免反复追问同一件事）。 */
    suspend fun markEventAsked(id: String, now: Long = System.currentTimeMillis()) {
        eventDao.markAsked(id, now)
    }

    suspend fun deleteEvent(id: String) = eventDao.delete(id)

    suspend fun deleteAllEvents(friendId: String) = eventDao.deleteByFriend(friendId)

    /**
     * 可进入上下文的已分享事件（仅当好友启用了重要回忆能力）。
     * 不再提起（dropped）的事件不进入上下文；不在事件能力启用时返回空。
     */
    suspend fun shareableEventsForContext(friendId: String): List<ImportantEvent> {
        val enabled = capabilityRepository.enabledFor(friendId)
        if (!RoleCapabilityPolicy.canUse(enabled, com.aichat.app.domain.role.CapabilityIds.COMPANION_IMPORTANT_EVENTS)) return emptyList()
        return eventDao.listShareableByFriend(friendId)
            .map { it.toDomain() }
            .filter { it.followUp != EventFollowUp.DROPPED }
    }

    /** 问候提示保存在 friend_capabilities 的 configJson 中（companion.greeting）。 */
    suspend fun greetingPrompts(friendId: String): GreetingPrompts =
        RoleConfigCodec.decodeGreeting(capabilityRepository.configJson(friendId, com.aichat.app.domain.role.CapabilityIds.COMPANION_GREETING))

    suspend fun saveGreetingPrompts(friendId: String, prompts: List<String>) {
        val clean = prompts.map { it.trim().take(RoleConfigCodec.MAX_GREETING_CHARS) }.filter { it.isNotEmpty() }.distinct()
            .take(RoleConfigCodec.MAX_GREETING_PROMPTS)
        capabilityRepository.saveConfig(
            friendId,
            com.aichat.app.domain.role.CapabilityIds.COMPANION_GREETING,
            RoleConfigCodec.encodeGreeting(GreetingPrompts(clean)),
        )
    }

    private fun MoodEntryEntity.toDomain() = MoodEntry(
        id = id, ownerFriendId = ownerFriendId, mood = mood, note = note,
        entryDate = entryDate, createdAt = createdAt, updatedAt = updatedAt, sourceMessageId = sourceMessageId,
    )

    private fun ImportantEventEntity.toDomain() = ImportantEvent(
        id = id, ownerFriendId = ownerFriendId, title = title, detail = detail,
        shareable = shareable, createdAt = createdAt, updatedAt = updatedAt, sourceMessageId = sourceMessageId,
        occurredAt = occurredAt, outcome = outcome, followUp = EventFollowUp.normalize(followUp), askedAt = askedAt,
    )
}
