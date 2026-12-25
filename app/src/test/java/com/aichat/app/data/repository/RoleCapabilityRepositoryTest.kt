package com.aichat.app.data.repository

import com.aichat.app.data.local.FriendCapabilityDao
import com.aichat.app.data.local.FriendCapabilityEntity
import com.aichat.app.domain.role.CapabilityIds
import com.aichat.app.domain.role.RoleCapabilityPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleCapabilityRepositoryTest {

    private class FakeDao : FriendCapabilityDao {
        val items = LinkedHashMap<String, FriendCapabilityEntity>()
        override fun observeByFriend(friendId: String): Flow<List<FriendCapabilityEntity>> =
            flowOf(items.values.filter { it.friendId == friendId })
        override suspend fun listByFriend(friendId: String) = items.values.filter { it.friendId == friendId }
        override suspend fun listAll() = items.values.toList()
        override suspend fun find(friendId: String, capabilityId: String) = items["$friendId/$capabilityId"]
        override suspend fun upsert(entity: FriendCapabilityEntity) { items["${entity.friendId}/${entity.capabilityId}"] = entity }
        override suspend fun upsertAll(items: List<FriendCapabilityEntity>) { items.forEach { upsert(it) } }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private val dao = FakeDao()
    private val repository = RoleCapabilityRepository(dao)

    @Test
    fun `friend without config rows defaults to legacy chat and memory`() = runTest {
        assertEquals(RoleCapabilityPolicy.legacyEnabled(), repository.enabledFor("old-friend"))
    }

    @Test
    fun `ensureConfigured does not overwrite existing config`() = runTest {
        repository.save("f1", setOf(CapabilityIds.STUDY_QUIZ))
        repository.ensureConfigured("f1", setOf(CapabilityIds.LIFE_TODO))
        val enabled = repository.enabledFor("f1")
        assertTrue(enabled.contains(CapabilityIds.STUDY_QUIZ))
        assertFalse(enabled.contains(CapabilityIds.LIFE_TODO))
    }

    @Test
    fun `save keeps always enabled and ignores unknown or planned ids`() = runTest {
        repository.save(
            "f1",
            setOf(CapabilityIds.STUDY_QUIZ, CapabilityIds.LIFE_TODO, "weird.id", CapabilityIds.COMPANION_MOOD_JOURNAL),
        )
        val enabled = repository.enabledFor("f1")
        assertEquals(setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ, CapabilityIds.LIFE_TODO, CapabilityIds.COMPANION_MOOD_JOURNAL), enabled)
        // 未知能力不会被写入启用行。
        assertEquals(
            setOf(CapabilityIds.CORE_CHAT, CapabilityIds.STUDY_QUIZ, CapabilityIds.LIFE_TODO, CapabilityIds.COMPANION_MOOD_JOURNAL),
            dao.listByFriend("f1").filter { it.enabled }.map { it.capabilityId }.toSet(),
        )
    }

    @Test
    fun `config json is preserved when toggling capability and saving set`() = runTest {
        repository.save("f1", setOf(CapabilityIds.STUDY_QUIZ, CapabilityIds.STUDY_EXPLAIN))
        repository.saveConfig("f1", CapabilityIds.STUDY_EXPLAIN, """{"subject":"数学"}""")
        repository.setEnabled("f1", CapabilityIds.STUDY_EXPLAIN, false)
        // 关闭后配置保留，重新开启仍可用。
        assertEquals("""{"subject":"数学"}""", repository.configJson("f1", CapabilityIds.STUDY_EXPLAIN))
        repository.setEnabled("f1", CapabilityIds.STUDY_EXPLAIN, true)
        assertEquals("""{"subject":"数学"}""", repository.configJson("f1", CapabilityIds.STUDY_EXPLAIN))
        repository.save("f1", setOf(CapabilityIds.STUDY_QUIZ))
        assertEquals("""{"subject":"数学"}""", repository.configJson("f1", CapabilityIds.STUDY_EXPLAIN))
    }

    @Test
    fun `configsFor returns only configured capabilities`() = runTest {
        repository.save("f1", setOf(CapabilityIds.STUDY_QUIZ))
        repository.saveConfig("f1", CapabilityIds.STUDY_QUIZ, """{"quizCount":3}""")
        assertEquals(mapOf(CapabilityIds.STUDY_QUIZ to """{"quizCount":3}"""), repository.configsFor("f1"))
    }

    @Test
    fun `turning off capability sets disabled flag but keeps row and data`() = runTest {
        repository.save("f1", setOf(CapabilityIds.STUDY_QUIZ))
        repository.setEnabled("f1", CapabilityIds.STUDY_QUIZ, false)
        assertFalse(repository.enabledFor("f1").contains(CapabilityIds.STUDY_QUIZ))
        val row = dao.find("f1", CapabilityIds.STUDY_QUIZ)
        assertTrue("row should be retained", row != null && !row.enabled)
        repository.setEnabled("f1", CapabilityIds.STUDY_QUIZ, true)
        assertTrue(repository.enabledFor("f1").contains(CapabilityIds.STUDY_QUIZ))
    }

    @Test
    fun `always enabled capability cannot be turned off`() = runTest {
        repository.save("f1", setOf(CapabilityIds.STUDY_QUIZ))
        repository.setEnabled("f1", CapabilityIds.CORE_CHAT, false)
        assertTrue(repository.enabledFor("f1").contains(CapabilityIds.CORE_CHAT))
    }
}
