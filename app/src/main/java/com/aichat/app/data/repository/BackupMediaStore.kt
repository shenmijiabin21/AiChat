package com.aichat.app.data.repository

import android.content.Context
import com.aichat.app.data.attachment.AttachmentRefs
import com.aichat.app.data.avatar.AvatarRefs
import com.aichat.app.data.background.BackgroundRefs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 备份包内媒体文件的读写抽象：路径只允许 avatars/<文件名> 与 backgrounds/<文件名>。 */
interface BackupMediaStore {
    fun read(path: String): ByteArray?
    fun write(path: String, bytes: ByteArray): Boolean
    fun delete(path: String)
}

@Singleton
class AppFilesBackupMediaStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : BackupMediaStore {

    private fun resolve(path: String): File? {
        if (!BackupValidator.isSafeMediaPath(path)) return null
        val dir = when {
            AvatarRefs.isImageRef(path) -> File(context.filesDir, AvatarRefs.DIR)
            BackgroundRefs.isImageRef(path) -> File(context.filesDir, BackgroundRefs.DIR)
            AttachmentRefs.isAttachmentRef(path) -> File(context.filesDir, AttachmentRefs.DIR)
            com.aichat.app.data.rolemodel.RoleModelRefs.isRef(path) -> File(context.filesDir, com.aichat.app.data.rolemodel.RoleModelRefs.DIR)
            else -> return null
        }
        val name = path.substringAfter('/')
        return File(dir, name)
    }

    override fun read(path: String): ByteArray? = runCatching {
        resolve(path)?.takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    override fun write(path: String, bytes: ByteArray): Boolean = runCatching {
        val file = resolve(path) ?: return false
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        true
    }.getOrDefault(false)

    override fun delete(path: String) {
        runCatching { resolve(path)?.delete() }
    }
}
