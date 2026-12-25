package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendCapabilityDao
import com.aichat.app.data.local.FriendCapabilityEntity
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 好友能力配置仓库：
 * - 没有配置记录的好友沿用旧版默认（聊天 + 长期记忆），升级不会自动开启新能力；
 * - 写入时补齐始终启用能力、过滤未知/规划中能力；
 * - 关闭能力只改开关，不删除任何业务数据。
 */
@Singleton
class RoleCapabilityRepository @Inject constructor(
    private val dao: FriendCapabilityDao,
) {
    fun observeEnabled(friendId: String): Flow<Set<String>> =
        dao.observeByFriend(friendId).map { rows -> resolve(friendId, rows) }

    /** 当前实际启用的能力集合（已按策略规范化）。 */
    suspend fun enabledFor(friendId: String): Set<String> =
        resolve(friendId, dao.listByFriend(friendId))

    /**
     * 初次创建/应用模板/导入时的初始配置行；已有配置记录的好友不会被覆盖。
     */
    suspend fun ensureConfigured(friendId: String, enabledIds: Set<String>, templateId: String? = null) {
        if (dao.listByFriend(friendId).isNotEmpty()) return
        save(friendId, enabledIds)
    }

    /** 保存启用集合（未知/规划中能力忽略，始终启用能力自动补上）。 */
    suspend fun save(friendId: String, enabledIds: Set<String>) {
        val now = System.currentTimeMillis()
        val effective = RoleCapabilityPolicy.effective(enabledIds)
        val rows = effective.map { capabilityId ->
            FriendCapabilityEntity(
                friendId = friendId,
                capabilityId = capabilityId,
                enabled = true,
                configVersion = 1,
                configJson = null,
                updatedAt = now,
            )
        }
        dao.upsertAll(rows)
        // 关掉列表里不再启用的能力记录（保留行并置为禁用，不删业务数据）。
        val known = rows.map { it.capabilityId }.toSet()
        dao.listByFriend(friendId)
            .filter { it.capabilityId !in known && it.enabled }
            .forEach { dao.upsert(it.copy(enabled = false, updatedAt = now)) }
    }

    suspend fun setEnabled(friendId: String, capabilityId: String, enabled: Boolean) {
        val current = enabledFor(friendId).toMutableSet()
        if (enabled) current += capabilityId else current -= capabilityId
        save(friendId, current)
    }

    suspend fun deleteByFriend(friendId: String) = dao.deleteByFriend(friendId)

    private fun resolve(friendId: String, rows: List<FriendCapabilityEntity>): Set<String> {
        if (rows.isEmpty()) return RoleCapabilityPolicy.legacyEnabled()
        return RoleCapabilityPolicy.effective(rows.filter { it.enabled }.map { it.capabilityId }.toSet())
    }
}
