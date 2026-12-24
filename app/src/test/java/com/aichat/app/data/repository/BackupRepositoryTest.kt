package com.aichat.app.data.repository

import com.aichat.app.data.local.BackupResult
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.GroupMemberDao
import com.aichat.app.data.local.GroupMemberEntity
import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MemoryEntity
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.MessageEntity
import com.aichat.app.data.local.ProviderDao
import com.aichat.app.data.local.ProviderEntity
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.local.ThreadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryTest {

    private class FakeFriendDao : FriendDao {
        val items = LinkedHashMap<String, FriendEntity>()
        override fun observeAll(): Flow<List<FriendEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<FriendEntity> = items.values.toList()
        override suspend fun findById(id: String): FriendEntity? = items[id]
        override suspend fun count(): Int = items.size
        override suspend fun upsert(entity: FriendEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
    }

    private class FakeThreadDao : ThreadDao {
        val items = LinkedHashMap<String, ThreadEntity>()
        override fun observeAll(): Flow<List<ThreadEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<ThreadEntity> = items.values.toList()
        override suspend fun findPrivateByFriend(friendId: String): ThreadEntity? = items.values.firstOrNull { it.friendId == friendId }
        override suspend fun findById(id: String): ThreadEntity? = items[id]
        override suspend fun upsert(entity: ThreadEntity) { items[entity.id] = entity }
        override suspend fun updateLastMessage(threadId: String, preview: String, at: Long, incrementUnread: Boolean) {}
        override suspend fun markRead(threadId: String) {}
        override suspend fun setPinned(threadId: String, pinned: Boolean) {}
        override suspend fun setMuted(threadId: String, muted: Boolean) {}
        override suspend fun setTitle(threadId: String, title: String) {}
        override suspend fun setSummary(threadId: String, summary: String) {}
        override suspend fun setSummaryWithCursor(threadId: String, summary: String, cursor: String?) {}
        override suspend fun delete(threadId: String) { items.remove(threadId) }
    }

    private class FakeMessageDao : MessageDao {
        val items = LinkedHashMap<String, MessageEntity>()
        override fun observeByThread(threadId: String): Flow<List<MessageEntity>> = flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listAll(): List<MessageEntity> = items.values.toList()
        override suspend fun listByThread(threadId: String): List<MessageEntity> = items.values.filter { it.threadId == threadId }
        override suspend fun listRecentByThread(threadId: String, limit: Int): List<MessageEntity> =
            items.values.filter { it.threadId == threadId }.takeLast(limit)
        override suspend fun findById(id: String): MessageEntity? = items[id]
        override suspend fun upsert(entity: MessageEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
    }

    private class FakeProviderDao : ProviderDao {
        val items = LinkedHashMap<String, ProviderEntity>()
        override fun observeAll(): Flow<List<ProviderEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<ProviderEntity> = items.values.toList()
        override suspend fun findFirstEnabled(): ProviderEntity? = items.values.firstOrNull { it.isEnabled }
        override suspend fun findById(id: String): ProviderEntity? = items[id]
        override suspend fun upsert(entity: ProviderEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
    }

    private class FakeMemoryDao : MemoryDao {
        val items = LinkedHashMap<String, MemoryEntity>()
        override fun observeAll(): Flow<List<MemoryEntity>> = flowOf(items.values.toList())
        override fun observeByFriend(friendId: String): Flow<List<MemoryEntity>> = flowOf(items.values.filter { it.friendId == friendId })
        override suspend fun listAll(): List<MemoryEntity> = items.values.toList()
        override suspend fun findById(id: String): MemoryEntity? = items[id]
        override suspend fun upsert(entity: MemoryEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private class FakeGroupMemberDao : GroupMemberDao {
        val items = LinkedHashMap<String, GroupMemberEntity>()
        override suspend fun listByThread(threadId: String): List<GroupMemberEntity> =
            items.values.filter { it.threadId == threadId }.sortedBy { it.sortOrder }
        override fun observeByThread(threadId: String): Flow<List<GroupMemberEntity>> =
            flowOf(items.values.filter { it.threadId == threadId })
        override suspend fun listAll(): List<GroupMemberEntity> = items.values.toList()
        override suspend fun maxSortOrder(threadId: String): Int =
            items.values.filter { it.threadId == threadId }.maxOfOrNull { it.sortOrder } ?: -1
        override suspend fun upsertAll(items: List<GroupMemberEntity>) {
            items.forEach { this.items["${it.threadId}/${it.friendId}"] = it }
        }
        override suspend fun delete(threadId: String, friendId: String) { items.remove("$threadId/$friendId") }
        override suspend fun deleteByThread(threadId: String) { items.values.removeAll { it.threadId == threadId } }
        override suspend fun deleteByFriend(friendId: String) { items.values.removeAll { it.friendId == friendId } }
    }

    private val friends = FakeFriendDao()
    private val threads = FakeThreadDao()
    private val messages = FakeMessageDao()
    private val providers = FakeProviderDao()
    private val memories = FakeMemoryDao()
    private val groups = FakeGroupMemberDao()
    private val repository = BackupRepository(friends, threads, messages, providers, memories, groups)

    private fun seed() {
        friends.items["f1"] = FriendEntity(
            id = "f1", name = "小艾", avatar = "🤖", signature = "签名", status = "online",
            systemPrompt = "人设", greeting = "你好", temperature = 0.8f,
            createdAt = 1, updatedAt = 2,
        )
        threads.items["t1"] = ThreadEntity(
            id = "t1", type = "PRIVATE", friendId = "f1", title = "小艾",
            lastMessagePreview = "你好", lastMessageAt = 3, createdAt = 1,
        )
        messages.items["m1"] = MessageEntity(
            id = "m1", threadId = "t1", senderType = "USER", senderFriendId = null,
            content = "你好", status = "COMPLETE", createdAt = 3,
        )
        providers.items["p1"] = ProviderEntity(
            id = "p1", type = "OPENAI_COMPAT", name = "DeepSeek", baseUrl = "https://api.deepseek.com/v1",
            modelIds = listOf("deepseek-chat"), defaultModel = "deepseek-chat",
            createdAt = 1, updatedAt = 1,
        )
        memories.items["mem1"] = MemoryEntity(
            id = "mem1", friendId = "f1", content = "用户喜欢猫", source = "DELETED_CHAT",
            enabled = true, createdAt = 5, updatedAt = 5,
        )
    }

    @Test
    fun `export contains data and never contains api key fields`() = runTest {
        seed()
        val json = repository.exportJson()
        assertTrue(json.contains("小艾"))
        assertTrue(json.contains("你好"))
        assertTrue(json.contains("deepseek-chat"))
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("sk-"))
    }

    @Test
    fun `round trip import restores entities into empty stores`() = runTest {
        seed()
        val json = repository.exportJson()
        val target = BackupRepository(FakeFriendDao(), FakeThreadDao(), FakeMessageDao(), FakeProviderDao(), FakeMemoryDao(), FakeGroupMemberDao())
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        val stats = (result as BackupResult.Success).stats
        assertEquals(1, stats.friends)
        assertEquals(1, stats.threads)
        assertEquals(1, stats.messages)
        assertEquals(1, stats.providers)
    }

    @Test
    fun `import rejects malformed json`() = runTest {
        val result = repository.importJson("not a json")
        assertTrue(result is BackupResult.Failure)
    }

    @Test
    fun `import resets missing image avatar to default emoji`() = runTest {
        val json = """{"schemaVersion":1,"exportedAt":1,"friends":[{"id":"f1","name":"小艾","avatar":"avatars/missing.jpg"}]}"""
        val targetFriends = FakeFriendDao()
        val target = BackupRepository(targetFriends, FakeThreadDao(), FakeMessageDao(), FakeProviderDao(), FakeMemoryDao(), FakeGroupMemberDao())
        val result = target.importJson(json)
        assertTrue(result is BackupResult.Success)
        assertEquals("🙂", targetFriends.items["f1"]?.avatar)
    }

    @Test
    fun `import keeps image avatar when file exists`() = runTest {
        val json = """{"schemaVersion":1,"exportedAt":1,"friends":[{"id":"f1","name":"小艾","avatar":"avatars/ok.jpg"}]}"""
        val targetFriends = FakeFriendDao()
        val target = BackupRepository(
            targetFriends, FakeThreadDao(), FakeMessageDao(), FakeProviderDao(), FakeMemoryDao(), FakeGroupMemberDao(),
            avatarChecker = { it == "avatars/ok.jpg" },
        )
        target.importJson(json)
        assertEquals("avatars/ok.jpg", targetFriends.items["f1"]?.avatar)
    }

    @Test
    fun `import rejects newer schema version`() = runTest {
        val result = repository.importJson("""{"schemaVersion":99,"exportedAt":1}""")
        assertTrue(result is BackupResult.Failure)
        assertTrue((result as BackupResult.Failure).message.contains("版本"))
    }
}
