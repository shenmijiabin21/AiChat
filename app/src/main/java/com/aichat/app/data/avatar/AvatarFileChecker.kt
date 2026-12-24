package com.aichat.app.data.avatar

/** 判断头像引用对应的本地文件是否存在（由 [AvatarStore] 实现；测试里可替换）。 */
fun interface AvatarFileChecker {
    fun exists(avatar: String): Boolean
}
