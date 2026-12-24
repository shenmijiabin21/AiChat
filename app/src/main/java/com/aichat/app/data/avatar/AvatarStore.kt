package com.aichat.app.data.avatar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 图片头像的本地存储：从相册 Uri 解码、缩小到最长边 512px、压缩为 JPEG 存到 filesDir/avatars/。
 * 返回值是写入 Friend.avatar 的相对路径（"avatars/<uuid>.jpg"）。
 */
@Singleton
class AvatarStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : AvatarFileChecker {
    private val dir: File get() = File(context.filesDir, AvatarRefs.DIR)

    suspend fun saveFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeScaled(uri) ?: return@runCatching null
            dir.mkdirs()
            val fileName = "${UUID.randomUUID()}.jpg"
            FileOutputStream(File(dir, fileName)).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            bitmap.recycle()
            "${AvatarRefs.DIR}/$fileName"
        }.getOrNull()
    }

    /** 删除头像文件；非图片引用（emoji / 短文本）安全忽略。 */
    fun delete(avatar: String?) {
        val name = avatar?.let { AvatarRefs.fileName(it) } ?: return
        runCatching { File(dir, name).delete() }
    }

    override fun exists(avatar: String): Boolean {
        val name = AvatarRefs.fileName(avatar) ?: return false
        return File(dir, name).isFile
    }

    private fun decodeScaled(uri: Uri): Bitmap? {
        // 只打开一次输入流并读入内存（头像通常只有几百 KB），避免对云端 URI 两次 openInputStream。
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > MAX_DIMENSION || bounds.outHeight / sample > MAX_DIMENSION) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val maxSide = maxOf(decoded.width, decoded.height)
        if (maxSide <= MAX_DIMENSION) return decoded

        val scale = MAX_DIMENSION.toFloat() / maxSide
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private companion object {
        const val MAX_DIMENSION = 512
        const val JPEG_QUALITY = 85
    }
}
