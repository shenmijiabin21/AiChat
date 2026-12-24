package com.aichat.app.data.avatar

/**
 * 头像字段（Friend.avatar）的约定：
 * - 以 "avatars/<文件名>" 开头表示图片头像，文件位于应用私有目录 filesDir/avatars/ 下；
 * - 其余内容（emoji / 短文本）表示文字头像。
 */
object AvatarRefs {
    const val DIR = "avatars"

    fun isImageRef(avatar: String): Boolean {
        if (!avatar.startsWith("$DIR/")) return false
        if (avatar.contains("..") || avatar.contains('\\')) return false
        val name = avatar.substringAfter('/')
        return name.isNotBlank() && !name.contains('/')
    }

    /** 返回头像文件名（仅文件名，不含目录）；不是图片引用时返回 null。 */
    fun fileName(avatar: String): String? = if (isImageRef(avatar)) avatar.substringAfter('/') else null

    /** 头像预览用文本：图片引用找不到文件时退化为默认 emoji，避免显示 "av" 之类的前两个字符。 */
    fun displayText(avatar: String): String {
        if (isImageRef(avatar)) return "🙂"
        return avatar.trim().take(2).ifEmpty { "🙂" }
    }
}
