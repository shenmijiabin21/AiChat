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
 * - 关闭能力只改开关，不删除任何业务数据，也保留该能力的 configJson（老师参数/问候提示）；
 * - 各能力的 configJson 只保存非私密参数，不保存心情/学习/待办等业务记录。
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

    /** 保存启用集合（未知/规划中能力忽略，始终启用能力自动补上），保留已有 configJson。 */
    suspend fun save(friendId: String, enabledIds: Set<String>) {
        val now = System.currentTimeMillis()
        val existing = dao.listByFriend(friendId).associateBy { it.capabilityId }
        val effective = RoleCapabilityPolicy.effective(enabledIds)
        val rows = effective.map { capabilityId ->
            FriendCapabilityEntity(
                friendId = friendId,
                capabilityId = capabilityId,
                enabled = true,
                configVersion = existing[capabilityId]?.configVersion ?: 1,
                configJson = existing[capabilityId]?.configJson,
                updatedAt = now,
            )
        }
        dao.upsertAll(rows)
        // 关掉列表里不再启用的能力记录（保留行与 configJson，不删业务数据）。
        val known = rows.map { it.capabilityId }.toSet()
        existing.values
            .filter { it.capabilityId !in known && it.enabled }
            .forEach { dao.upsert(it.copy(enabled = false, updatedAt = now)) }
    }

    suspend fun setEnabled(friendId: String, capabilityId: String, enabled: Boolean) {
        val current = enabledFor(friendId).toMutableSet()
        if (enabled) current += capabilityId else current -= capabilityId
        save(friendId, current)
    }

    /** 读取某能力的 configJson（不在启用/无配置返回 null）。 */
    suspend fun configJson(friendId: String, capabilityId: String): String? =
        dao.find(friendId, capabilityId)?.configJson

    /**
     * 写入某能力的 configJson；若该能力尚未启用，同时补充一条启用行（用户主动修改该能力设置）。
     * configJson 为空串时清除。
     */
    suspend fun saveConfig(friendId: String, capabilityId: String, configJson: String?) {
        val clean = configJson?.takeIf { it.isNotBlank() }
        val existing = dao.find(friendId, capabilityId)
        val now = System.currentTimeMillis()
        if (existing == null) {
            if (clean == null) return
            val enabled = capabilityId in enabledFor(friendId)
            dao.upsert(
                FriendCapabilityEntity(
                    friendId = friendId,
                    capabilityId = capabilityId,
                    enabled = enabled,
                    configVersion = 1,
                    configJson = clean,
                    updatedAt = now,
                )
            )
        } else {
            dao.upsert(existing.copy(configJson = clean, updatedAt = now))
        }
    }

    /** 读取全部 configJson（导出角色配置包用）。 */
    suspend fun configsFor(friendId: String): Map<String, String> =
        dao.listByFriend(friendId).mapNotNull { row -> row.configJson?.let { row.capabilityId to it } }.toMap()

    suspend fun deleteByFriend(friendId: String) = dao.deleteByFriend(friendId)

    private fun resolve(friendId: String, rows: List<FriendCapabilityEntity>): Set<String> {
        if (rows.isEmpty()) return RoleCapabilityPolicy.legacyEnabled()
        return RoleCapabilityPolicy.effective(rows.filter { it.enabled }.map { it.capabilityId }.toSet())
    }
}
