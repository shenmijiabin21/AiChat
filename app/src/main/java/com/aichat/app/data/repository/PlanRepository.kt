package com.aichat.app.data.repository

import com.aichat.app.data.local.PlanItemDao
import com.aichat.app.data.local.PlanItemEntity
import com.aichat.app.domain.model.PlanItem
import com.aichat.app.domain.model.PlanState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 生活/旅行规划方案（P6-04）：每个好友可有多个方案；
 * 草稿（DRAFT）与已确认（CONFIRMED）分开，修改保存生成新版本并记录变更摘要；
 * 只有用户确认操作才写入，模型建议不直接落库。
 */
@Singleton
class PlanRepository @Inject constructor(
    private val planDao: PlanItemDao,
) {
    fun observePlans(friendId: String): Flow<List<PlanItem>> =
        planDao.observeByFriend(friendId).map { list -> list.map { it.toDomain() } }

    suspend fun listPlans(friendId: String): List<PlanItem> = planDao.listByFriend(friendId).map { it.toDomain() }

    suspend fun get(id: String): PlanItem? = planDao.findById(id)?.toDomain()

    /** 当前有效方案：优先已确认的最新一份，没有则取最近更新的草稿；用于上下文。 */
    suspend fun activePlan(friendId: String): PlanItem? {
        val all = planDao.listByFriend(friendId).map { it.toDomain() }
        return all.firstOrNull { it.isConfirmed } ?: all.firstOrNull { it.state == PlanState.CONFIRMED } ?: all.firstOrNull()
    }

    suspend fun createPlan(
        friendId: String,
        title: String,
        constraints: String = "",
        content: String = "",
        state: String = PlanState.DRAFT,
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
    ): PlanItem {
        val entity = PlanItemEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            title = title.trim().take(80).ifEmpty { "未命名方案" },
            constraints = constraints.trim().take(2000),
            content = content.trim().take(8000),
            state = if (state == PlanState.CONFIRMED) PlanState.CONFIRMED else PlanState.DRAFT,
            version = 1,
            changeNote = "初始版本",
            history = "v1：初始版本",
            createdAt = now,
            updatedAt = now,
            sourceMessageId = sourceMessageId,
        )
        planDao.upsert(entity)
        return entity.toDomain()
    }

    /**
     * 修改并保存方案：版本号 +1，追加变更摘要到历史；不改变已确认方案的其他字段与关联业务数据。
     * 对已确认方案修改后仍保持 CONFERRMED 需要显式 confirm；这里按当前状态保留。
     */
    suspend fun updatePlan(
        id: String,
        title: String? = null,
        constraints: String? = null,
        content: String? = null,
        changeNote: String,
        now: Long = System.currentTimeMillis(),
    ): PlanItem? {
        val existing = planDao.findById(id) ?: return null
        val nextVersion = existing.version + 1
        val cleanNote = changeNote.trim().take(300).ifEmpty { "修改" }
        val history = listOfNotNull(existing.history?.takeIf { it.isNotBlank() }, "v$nextVersion：$cleanNote").joinToString("\n").take(4000)
        val updated = existing.copy(
            title = title?.trim()?.take(80)?.ifEmpty { existing.title } ?: existing.title,
            constraints = constraints?.trim()?.take(2000) ?: existing.constraints,
            content = content?.trim()?.take(8000) ?: existing.content,
            version = nextVersion,
            changeNote = cleanNote,
            history = history,
            updatedAt = now,
        )
        planDao.upsert(updated)
        return updated.toDomain()
    }

    /** 把草稿确认为当前有效方案；同一好友其他已确认方案保持不变（可并存，上下文取最近更新的）。 */
    suspend fun confirmPlan(id: String, now: Long = System.currentTimeMillis()): PlanItem? {
        val existing = planDao.findById(id) ?: return null
        val nextVersion = existing.version + 1
        val updated = existing.copy(
            state = PlanState.CONFIRMED,
            version = nextVersion,
            changeNote = "确认方案",
            history = listOfNotNull(existing.history?.takeIf { it.isNotBlank() }, "v$nextVersion：确认方案").joinToString("\n").take(4000),
            updatedAt = now,
        )
        planDao.upsert(updated)
        return updated.toDomain()
    }

    /** 从已确认回退到草稿（继续修改）。 */
    suspend fun reopenDraft(id: String, now: Long = System.currentTimeMillis()): PlanItem? {
        val existing = planDao.findById(id) ?: return null
        val updated = existing.copy(state = PlanState.DRAFT, changeNote = "改为草稿继续修改", updatedAt = now)
        planDao.upsert(updated)
        return updated.toDomain()
    }

    suspend fun deletePlan(id: String) = planDao.delete(id)

    suspend fun deleteAll(friendId: String) = planDao.deleteByFriend(friendId)

    private fun PlanItemEntity.toDomain() = PlanItem(
        id = id, ownerFriendId = ownerFriendId, title = title, constraints = constraints, content = content,
        state = state, version = version, changeNote = changeNote, history = history,
        createdAt = createdAt, updatedAt = updatedAt, sourceMessageId = sourceMessageId,
    )
}
