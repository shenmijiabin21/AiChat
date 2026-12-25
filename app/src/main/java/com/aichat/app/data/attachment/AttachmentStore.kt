package com.aichat.app.data.attachment

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.aichat.app.domain.model.PendingAttachment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 读取附件文件与编码为请求内容；显示层也通过 [resolveFile] 拿到本地文件。 */
fun interface AttachmentFileChecker {
    fun exists(path: String): Boolean
}

interface AttachmentFileStore {
    fun resolveFile(path: String): File?
    fun readBytes(path: String): ByteArray?
}

/**
 * 图片附件存储：从相册 Uri 读取、按 EXIF 方向旋转、缩小到最长边 1280px 并以 JPEG 重新压缩保存
 * （重新编码会丢弃原始 EXIF，包括拍摄位置等隐私信息），路径记录为 "attachments/<uuid>.jpg"。
 */
@Singleton
class AttachmentStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : AttachmentFileChecker, AttachmentFileStore {
    private val dir: File get() = File(context.filesDir, AttachmentRefs.DIR)

    suspend fun saveFromUri(uri: Uri): PendingAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            val bitmap = decodeScaled(bytes) ?: return@runCatching null
            dir.mkdirs()
            val fileName = "${UUID.randomUUID()}.jpg"
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            val width = bitmap.width
            val height = bitmap.height
            bitmap.recycle()
            PendingAttachment(
                id = UUID.randomUUID().toString(),
                mimeType = "image/jpeg",
                filePath = "${AttachmentRefs.DIR}/$fileName",
                width = width,
                height = height,
                sizeBytes = file.length(),
            )
        }.getOrNull()
    }

    fun delete(path: String?) {
        val name = AttachmentRefs.fileName(path) ?: return
        runCatching { File(dir, name).delete() }
    }

    fun deleteAll(paths: Collection<String>) {
        paths.forEach(::delete)
    }

    override fun exists(path: String): Boolean {
        val name = AttachmentRefs.fileName(path) ?: return false
        return File(dir, name).isFile
    }

    override fun resolveFile(path: String): File? {
        val name = AttachmentRefs.fileName(path) ?: return null
        return File(dir, name).takeIf { it.isFile }
    }

    override fun readBytes(path: String): ByteArray? = runCatching {
        resolveFile(path)?.readBytes()
    }.getOrNull()

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > MAX_DIMENSION || bounds.outHeight / sample > MAX_DIMENSION) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val rotated = applyExifRotation(bytes, decoded)
        val maxSide = maxOf(rotated.width, rotated.height)
        if (maxSide <= MAX_DIMENSION) return rotated
        val scale = MAX_DIMENSION.toFloat() / maxSide
        val scaled = Bitmap.createScaledBitmap(
            rotated,
            (rotated.width * scale).toInt().coerceAtLeast(1),
            (rotated.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== rotated) rotated.recycle()
        return scaled
    }

    /** 按 EXIF Orientation 旋转/镜像，保证发送给视觉模型与本地显示的图片方向正确。 */
    private fun applyExifRotation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val result = runCatching { Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true) }.getOrNull()
            ?: return bitmap
        if (result !== bitmap) bitmap.recycle()
        return result
    }

    companion object {
        const val MAX_DIMENSION = 1280
        const val JPEG_QUALITY = 82
    }
}
