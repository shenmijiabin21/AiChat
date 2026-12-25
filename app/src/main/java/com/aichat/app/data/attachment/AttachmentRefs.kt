package com.aichat.app.data.attachment

/** 图片附件的相对路径与安全校验。路径统一为 "attachments/<文件名>"。 */
object AttachmentRefs {
    const val DIR = "attachments"

    val SAFE_FILE_NAME = Regex("^[A-Za-z0-9._-]{1,128}$")

    fun isAttachmentRef(path: String?): Boolean {
        val value = path?.trim().orEmpty()
        if (!value.startsWith("$DIR/")) return false
        val name = value.removePrefix("$DIR/")
        return !name.contains('/') && !name.contains('\\') && name != "." && name != ".." && SAFE_FILE_NAME.matches(name)
    }

    fun fileName(path: String?): String? {
        if (!isAttachmentRef(path)) return null
        return path!!.trim().removePrefix("$DIR/")
    }
}
