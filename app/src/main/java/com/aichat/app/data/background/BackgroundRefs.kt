package com.aichat.app.data.background

import android.content.Context
import java.io.File

/**
 * 聊天背景引用约定：以 "backgrounds/<文件名>" 开头表示用户上传的图片，
 * 文件位于应用私有目录 filesDir/backgrounds/ 下；空串或其它内容视为未设置。
 */
object BackgroundRefs {
    const val DIR = "backgrounds"

    fun isImageRef(ref: String?): Boolean {
        if (ref == null || !ref.startsWith("$DIR/")) return false
        if (ref.contains("..") || ref.contains('\\')) return false
        val name = ref.substringAfter('/')
        return name.isNotBlank() && !name.contains('/')
    }

    fun fileName(ref: String?): String? = if (isImageRef(ref)) ref!!.substringAfter('/') else null

    fun resolve(context: Context, ref: String?): File? {
        val name = fileName(ref) ?: return null
        return File(File(context.filesDir, DIR), name).takeIf { it.isFile }
    }
}
