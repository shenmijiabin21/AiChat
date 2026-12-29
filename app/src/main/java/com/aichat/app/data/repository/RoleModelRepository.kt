package com.aichat.app.data.repository

import android.net.Uri
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.FriendModelDao
import com.aichat.app.data.local.FriendModelEntity
import com.aichat.app.data.rolemodel.RoleModelFileStore
import com.aichat.app.data.rolemodel.RoleOutfit
import com.aichat.app.data.rolemodel.RoleModelRefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 好友当前 3D 形象状态：
 * ref 为有效本地引用（null 表示使用内置默认人物）；missing 表示原绑定文件已缺失；
 * outfit 为内置人物单品穿搭规范键（始终有值，默认穿搭为 RoleOutfit.DEFAULT）。
 */
data class RoleModelStatus(
    val ref: String? = null,
    val missing: Boolean = false,
    val outfit: String = RoleOutfit.DEFAULT,
)

sealed interface RoleModelImport {
    data class Bound(val ref: String) : RoleModelImport
    data class Failed(val message: String) : RoleModelImport
}

/**
 * 好友 3D 模型绑定仓库：
 * - 每个好友最多绑定一个本地 VRM 引用；未绑定、引用失效或文件缺失时回退内置默认人物；
 * - 绑定只在校验通过且文件存在后提交，失败保留原有绑定；
 * - 文件按引用计数清理：删除好友、恢复默认或替换绑定后，仅当没有其他好友引用时删除文件。
 */
@Singleton
class RoleModelRepository @Inject constructor(
    private val dao: FriendModelDao,
    private val friendDao: FriendDao,
    private val store: RoleModelFileStore,
) {
    /** 观察好友当前形象状态（含文件缺失回退）。 */
    fun observeStatus(friendId: String): Flow<RoleModelStatus> =
        dao.observeByFriend(friendId).map { entity ->
            val raw = entity?.modelRef
            val outfit = RoleOutfit.sanitize(entity?.outfit)
            when {
                raw == null -> RoleModelStatus(outfit = outfit)
                !RoleModelRefs.isRef(raw) -> RoleModelStatus(missing = true, outfit = outfit)
                store.exists(raw) -> RoleModelStatus(ref = raw, outfit = outfit)
                else -> RoleModelStatus(missing = true, outfit = outfit)
            }
        }

    /** 读取有效引用；文件缺失/引用非法时回退内置（返回 null）。 */
    suspend fun effectiveRef(friendId: String): String? {
        val ref = dao.findById(friendId)?.modelRef
        if (!RoleModelRefs.isRef(ref)) return null
        return if (store.exists(ref)) ref else null
    }

    /** 按白名单流式读取已绑定模型文件；引用非法或文件不存在返回 null。 */
    fun openStream(ref: String?): java.io.InputStream? =
        if (RoleModelRefs.isRef(ref)) store.openStream(ref) else null

    /** 读取原始引用（不做文件存在性检查；备份导出与编辑页提示用）。 */
    suspend fun storedRef(friendId: String): String? = dao.findById(friendId)?.modelRef?.takeIf { RoleModelRefs.isRef(it) }

    /** 绑定本地模型：好友存在、引用合法且文件存在时才写入；返回是否成功。替换旧引用时清理不再使用的旧文件。 */
    suspend fun bind(friendId: String, ref: String): Boolean {
        if (!RoleModelRefs.isRef(ref)) return false
        if (friendDao.findById(friendId) == null) return false
        if (!store.exists(ref)) return false
        val previous = dao.findById(friendId)
        // 换模型不重置该好友已选的内置穿搭：恢复内置人物时仍按原穿搭显示。
        dao.upsert(
            FriendModelEntity(
                friendId = friendId,
                modelRef = ref,
                updatedAt = System.currentTimeMillis(),
                outfit = previous?.outfit,
            )
        )
        val old = previous?.modelRef
        if (old != null && old != ref) discardIfUnreferenced(old)
        return true
    }

    /** 第一阶段：复制并校验用户选中的 VRM，返回私有目录引用；此时尚未绑定，待渲染层确认首帧后再提交。 */
    suspend fun stageFromUri(uri: Uri): RoleModelImport = stageFrom { store.openUri(uri) }

    /** 与 [stageFromUri] 相同，但由调用方提供输入流（便于不依赖 Android 的测试）。 */
    suspend fun stageFrom(open: () -> java.io.InputStream?): RoleModelImport = withContext(Dispatchers.IO) {
        when (val saved = store.saveFrom(open)) {
            is RoleModelFileStore.SaveResult.Failed -> RoleModelImport.Failed(saved.message)
            is RoleModelFileStore.SaveResult.Saved -> RoleModelImport.Bound(saved.ref)
        }
    }

    /** 第二阶段：候选模型首帧成功后提交绑定；失败保留原绑定。 */
    suspend fun commitStaged(friendId: String, ref: String): Boolean = bind(friendId, ref)

    /** 恢复内置人物：删除绑定记录并清理不再被引用的文件。 */
    suspend fun reset(friendId: String) {
        val entity = dao.findById(friendId) ?: return
        val old = entity.modelRef
        // 保留已选穿搭：只清空模型引用；没有穿搭记录时继续删除整行。
        if (entity.outfit == null) {
            dao.delete(friendId)
        } else {
            dao.upsert(entity.copy(modelRef = null, updatedAt = System.currentTimeMillis()))
        }
        discardIfUnreferenced(old)
    }

    /**
     * 保存好友当前的内置人物穿搭。键会被规范化为 RoleOutfit 的紧凑格式；
     * 默认穿搭不落库（没有模型引用时整行删除），避免产生空绑定记录。
     */
    suspend fun setOutfit(friendId: String, key: String): Boolean {
        if (friendDao.findById(friendId) == null) return false
        val previous = dao.findById(friendId)
        val outfit = RoleOutfit.sanitize(key).takeUnless { it == RoleOutfit.DEFAULT }
        if (outfit == null && previous?.modelRef == null) {
            if (previous != null) dao.delete(friendId)
            return true
        }
        dao.upsert(
            FriendModelEntity(
                friendId = friendId,
                modelRef = previous?.modelRef,
                updatedAt = System.currentTimeMillis(),
                outfit = outfit,
            )
        )
        return true
    }

    /** 删除好友后清理其绑定：删记录并按引用计数清理文件（调用方在好友删除事务完成后调用）。 */
    suspend fun releaseForDeletedFriend(friendId: String, ref: String?) {
        if (ref == null) return
        dao.delete(friendId)
        discardIfUnreferenced(ref)
    }

    /** 仅在没有任何好友引用时删除文件（新建好友取消编辑、导入失败、替换绑定等场景）。 */
    suspend fun discardIfUnreferenced(ref: String?) {
        if (!RoleModelRefs.isRef(ref)) return
        val referenced = dao.listAll().any { it.modelRef == ref }
        if (!referenced) store.delete(ref)
    }
}
