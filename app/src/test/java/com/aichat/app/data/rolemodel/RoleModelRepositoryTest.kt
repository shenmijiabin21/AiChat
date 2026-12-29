package com.aichat.app.data.rolemodel

import android.net.Uri
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendEntity
import com.aichat.app.data.local.FriendModelDao
import com.aichat.app.data.local.FriendModelEntity
import com.aichat.app.data.repository.RoleModelImport
import com.aichat.app.data.repository.RoleModelRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class RoleModelRepositoryTest {

    private class FakeFriendDao : FriendDao {
        val items = LinkedHashMap<String, FriendEntity>()
        override fun observeAll(): Flow<List<FriendEntity>> = flowOf(items.values.toList())
        override suspend fun listAll(): List<FriendEntity> = items.values.toList()
        override suspend fun findById(id: String): FriendEntity? = items[id]
        override suspend fun count(): Int = items.size
        override suspend fun upsert(entity: FriendEntity) { items[entity.id] = entity }
        override suspend fun delete(id: String) { items.remove(id) }
    }

    private class FakeModelDao : FriendModelDao {
        val items = LinkedHashMap<String, FriendModelEntity>()
        override suspend fun findById(friendId: String): FriendModelEntity? = items[friendId]
        override fun observeByFriend(friendId: String): Flow<FriendModelEntity?> = flowOf(items[friendId])
        override suspend fun listAll(): List<FriendModelEntity> = items.values.toList()
        override suspend fun upsert(entity: FriendModelEntity) { items[entity.friendId] = entity }
        override suspend fun upsertAll(items: List<FriendModelEntity>) { items.forEach { upsert(it) } }
        override suspend fun delete(friendId: String) { items.remove(friendId) }
    }

    /** 内存文件存储：不依赖 Android ContentResolver/文件系统。 */
    private class FakeStore : RoleModelFileStore {
        val files = LinkedHashMap<String, ByteArray>()
        var nextRef = 0
        var saveResult: (() -> RoleModelFileStore.SaveResult)? = null
        override fun openUri(uri: Uri): InputStream? = ByteArrayInputStream(byteArrayOf(1))
        override suspend fun saveFrom(open: () -> InputStream?): RoleModelFileStore.SaveResult {
            saveResult?.let { return it() }
            open() ?: return RoleModelFileStore.SaveResult.Failed("无法读取")
            val ref = "role_models/${nextRef++}.vrm"
            files[ref] = byteArrayOf(1)
            return RoleModelFileStore.SaveResult.Saved(ref)
        }
        override fun exists(ref: String?): Boolean = ref != null && files.containsKey(ref)
        override fun openStream(ref: String?): InputStream? = ref?.let { files[it] }?.inputStream()
        override fun delete(ref: String?) { files.remove(ref) }
        override fun toString() = "FakeStore(${files.keys})"
    }

    private fun friend(id: String) = FriendEntity(
        id = id, name = "好友$id", avatar = "🙂", signature = "", status = "online",
        systemPrompt = "", greeting = "", createdAt = 1, updatedAt = 1,
    )

    private fun newRepo(): Triple<RoleModelRepository, FakeModelDao, FakeStore> {
        val friendDao = FakeFriendDao().apply { items["f1"] = friend("f1"); items["f2"] = friend("f2") }
        val dao = FakeModelDao()
        val store = FakeStore()
        return Triple(RoleModelRepository(dao, friendDao, store), dao, store)
    }

    @Test
    fun `unbound friend uses default and missing file falls back with flag`() = runTest {
        val (repo, dao, store) = newRepo()
        assertEquals(null, repo.effectiveRef("f1"))
        assertEquals(false, repo.observeStatus("f1").first().missing)

        dao.upsert(FriendModelEntity("f1", "role_models/gone.vrm", 1))
        assertNull(repo.effectiveRef("f1"))
        val status = repo.observeStatus("f1").first()
        assertNull(status.ref)
        assertTrue(status.missing)

        // 文件补齐后恢复绑定状态。
        store.files["role_models/gone.vrm"] = byteArrayOf(1)
        assertEquals("role_models/gone.vrm", repo.observeStatus("f1").first().ref)
    }

    @Test
    fun `bind rejects invalid missing or unknown friend`() = runTest {
        val (repo, dao, store) = newRepo()
        assertFalse(repo.bind("nobody", "role_models/a.vrm"))
        assertFalse(repo.bind("f1", "role_models/missing.vrm"))
        assertFalse(repo.bind("f1", "role_models/../a.vrm"))
        store.files["role_models/a.vrm"] = byteArrayOf(1)
        assertTrue(repo.bind("f1", "role_models/a.vrm"))
        assertEquals("role_models/a.vrm", dao.items.getValue("f1").modelRef)
    }

    @Test
    fun `two friends keep independent bindings`() = runTest {
        val (repo, _, store) = newRepo()
        store.files["role_models/a.vrm"] = byteArrayOf(1)
        store.files["role_models/b.vrm"] = byteArrayOf(2)
        assertTrue(repo.bind("f1", "role_models/a.vrm"))
        assertTrue(repo.bind("f2", "role_models/b.vrm"))
        assertEquals("role_models/a.vrm", repo.effectiveRef("f1"))
        assertEquals("role_models/b.vrm", repo.effectiveRef("f2"))
    }

    @Test
    fun `replace and reset keep shared file until last reference is gone`() = runTest {
        val (repo, dao, store) = newRepo()
        store.files["role_models/shared.vrm"] = byteArrayOf(1)
        store.files["role_models/new.vrm"] = byteArrayOf(2)
        assertTrue(repo.bind("f1", "role_models/shared.vrm"))
        assertTrue(repo.bind("f2", "role_models/shared.vrm"))

        repo.reset("f1")
        assertTrue(store.exists("role_models/shared.vrm"))
        assertNull(dao.items["f1"]?.modelRef?.takeIf { it.isNotBlank() })

        repo.reset("f2")
        assertFalse(store.exists("role_models/shared.vrm"))
    }

    @Test
    fun `bind replacement deletes only unreferenced old file`() = runTest {
        val (repo, _, store) = newRepo()
        store.files["role_models/old.vrm"] = byteArrayOf(1)
        store.files["role_models/new.vrm"] = byteArrayOf(2)
        assertTrue(repo.bind("f1", "role_models/old.vrm"))
        assertTrue(repo.bind("f1", "role_models/new.vrm"))
        assertFalse(store.exists("role_models/old.vrm"))
        assertTrue(store.exists("role_models/new.vrm"))
    }

    @Test
    fun `staged candidate is not bound until committed and rejected candidate is deleted`() = runTest {
        val (repo, dao, store) = newRepo()
        val staged = repo.stageFrom { ByteArrayInputStream(byteArrayOf(1)) }
        assertTrue(staged is RoleModelImport.Bound)
        val ref = (staged as RoleModelImport.Bound).ref
        assertNull(dao.items["f1"])
        assertTrue(store.exists(ref))

        assertTrue(repo.commitStaged("f1", ref))
        assertEquals(ref, dao.items.getValue("f1").modelRef)

        val rejected = (repo.stageFrom { ByteArrayInputStream(byteArrayOf(2)) } as RoleModelImport.Bound).ref
        repo.discardIfUnreferenced(rejected)
        assertFalse(store.exists(rejected))
        assertTrue(store.exists(ref))
    }

    @Test
    fun `save failure leaves existing binding untouched`() = runTest {
        val (repo, dao, store) = newRepo()
        store.files["role_models/keep.vrm"] = byteArrayOf(1)
        assertTrue(repo.bind("f1", "role_models/keep.vrm"))
        store.saveResult = { RoleModelFileStore.SaveResult.Failed("不是 VRM 文件") }
        val result = repo.stageFrom { ByteArrayInputStream(byteArrayOf(3)) }
        assertTrue(result is RoleModelImport.Failed)
        assertEquals("role_models/keep.vrm", dao.items.getValue("f1").modelRef)
    }

    // ---- v0.9.2：内置人物单品换装 ----

    @Test
    fun `outfit is saved for builtin friend and survives binding and resetting a model`() = runTest {
        val (repo, dao, store) = newRepo()
        assertTrue(repo.setOutfit("f1", "top-sailor|bottom-plum|shoes-cocoa"))
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", repo.observeStatus("f1").first().outfit)
        assertNull(repo.effectiveRef("f1"))

        // 绑定导入模型不清空已选穿搭；恢复内置人物后继续按它显示。
        store.files["role_models/a.vrm"] = byteArrayOf(1)
        assertTrue(repo.bind("f1", "role_models/a.vrm"))
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", dao.items.getValue("f1").outfit)

        repo.reset("f1")
        assertNull(dao.items.getValue("f1").modelRef)
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", dao.items.getValue("f1").outfit)
        assertEquals("top-sailor|bottom-plum|shoes-cocoa", repo.observeStatus("f1").first().outfit)
    }

    @Test
    fun `unknown outfit keys normalize and default outfit leaves no empty row`() = runTest {
        val (repo, dao, _) = newRepo()
        assertFalse(repo.setOutfit("nobody", "top-sailor|bottom-plum|shoes-cocoa"))

        // 未知键规范化后是默认穿搭：没有模型引用时不产生空绑定记录。
        assertTrue(repo.setOutfit("f1", "bogus"))
        assertNull(dao.items["f1"])
        assertEquals(RoleOutfit.DEFAULT, repo.observeStatus("f1").first().outfit)

        assertTrue(repo.setOutfit("f1", "top-ink|nonsense|shoes-ivory"))
        assertEquals("top-ink|bottom-slate|shoes-ivory", dao.items.getValue("f1").outfit)

        assertTrue(repo.setOutfit("f1", RoleOutfit.DEFAULT))
        assertNull(dao.items["f1"])
    }

    @Test
    fun `replacing a model keeps its outfit and two friends keep outfits apart`() = runTest {
        val (repo, dao, store) = newRepo()
        store.files["role_models/old.vrm"] = byteArrayOf(1)
        store.files["role_models/new.vrm"] = byteArrayOf(2)
        assertTrue(repo.bind("f1", "role_models/old.vrm"))
        assertTrue(repo.setOutfit("f1", "top-sailor|bottom-slate|shoes-cocoa"))
        assertTrue(repo.setOutfit("f2", "top-ink|bottom-plum|shoes-ivory"))
        assertTrue(repo.bind("f1", "role_models/new.vrm"))

        assertEquals("role_models/new.vrm", dao.items.getValue("f1").modelRef)
        assertEquals("top-sailor|bottom-slate|shoes-cocoa", dao.items.getValue("f1").outfit)
        assertEquals("top-ink|bottom-plum|shoes-ivory", dao.items.getValue("f2").outfit)
    }
}
