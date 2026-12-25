package com.aichat.app.data.background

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
 * 聊天背景图片的本地存储：从相册 Uri 读取、缩小到最长边 1600px、压缩为 JPEG 存到 filesDir/backgrounds/。
 * 返回值是写入 AppSettings.chatBackground 的相对引用（"backgrounds/<uuid>.jpg"）。
 */
@Singleton
class BackgroundStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir: File get() = File(context.filesDir, BackgroundRefs.DIR)

    suspend fun saveFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeScaled(uri) ?: return@runCatching null
            dir.mkdirs()
            val fileName = "${UUID.randomUUID()}.jpg"
            FileOutputStream(File(dir, fileName)).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            bitmap.recycle()
            "${BackgroundRefs.DIR}/$fileName"
        }.getOrNull()
    }

    fun delete(ref: String?) {
        val name = BackgroundRefs.fileName(ref) ?: return
        runCatching { File(dir, name).delete() }
    }

    private fun decodeScaled(uri: Uri): Bitmap? {
        // 一次读入内存后再解析边界，避免对云端 URI 两次 openInputStream。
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
        const val MAX_DIMENSION = 1600
        const val JPEG_QUALITY = 88
    }
}
