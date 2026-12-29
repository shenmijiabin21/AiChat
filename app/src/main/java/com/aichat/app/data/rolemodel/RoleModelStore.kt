package com.aichat.app.data.rolemodel

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 本地 VRM 人物文件读写抽象：路径只允许 role_models/<文件名>.vrm（测试可替换）。 */
interface RoleModelFileStore {
    sealed interface SaveResult {
        data class Saved(val ref: String) : SaveResult
        data class Failed(val message: String) : SaveResult
    }

    /** 打开用户选中的文件流（生产实现读取 ContentResolver；测试可替换）。 */
    fun openUri(uri: Uri): InputStream?

    /** 读取输入流，校验通过后复制到私有目录；失败时不留下任何文件。 */
    suspend fun saveFrom(open: () -> InputStream?): SaveResult

    fun exists(ref: String?): Boolean

    /** 以流读取已保存模型；不存在或引用非法返回 null。 */
    fun openStream(ref: String?): InputStream?

    fun delete(ref: String?)
}

@Singleton
class RoleModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : RoleModelFileStore {
    private val dir: File get() = File(context.filesDir, RoleModelRefs.DIR)

    override fun openUri(uri: Uri): InputStream? =
        runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()

    override suspend fun saveFrom(open: () -> InputStream?): RoleModelFileStore.SaveResult = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            open()?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > RoleModelValidator.MAX_BYTES) return@runCatching null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return@withContext RoleModelFileStore.SaveResult.Failed("无法读取所选文件，或文件超过 32 MiB")
        when (val check = RoleModelValidator.validate(bytes)) {
            is RoleModelCheck.Invalid -> return@withContext RoleModelFileStore.SaveResult.Failed(check.reason)
            RoleModelCheck.Valid -> Unit
        }
        runCatching {
            dir.mkdirs()
            val name = "${UUID.randomUUID()}.vrm"
            File(dir, name).writeBytes(bytes)
            RoleModelFileStore.SaveResult.Saved("${RoleModelRefs.DIR}/$name")
        }.getOrElse { error ->
            RoleModelFileStore.SaveResult.Failed("保存模型失败：${error.message ?: "无法写入"}")
        }
    }

    override fun exists(ref: String?): Boolean {
        val name = RoleModelRefs.fileName(ref) ?: return false
        return File(dir, name).isFile
    }

    override fun openStream(ref: String?): InputStream? {
        val name = RoleModelRefs.fileName(ref) ?: return null
        val file = File(dir, name)
        if (!file.isFile) return null
        return runCatching { file.inputStream() }.getOrNull()
    }

    override fun delete(ref: String?) {
        val name = RoleModelRefs.fileName(ref) ?: return
        runCatching { File(dir, name).delete() }
    }
}
