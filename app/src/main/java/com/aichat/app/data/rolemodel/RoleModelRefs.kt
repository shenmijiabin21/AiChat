package com.aichat.app.data.rolemodel

/**
 * 3D 角色模型引用约定：
 * - 以 "role_models/<文件名>" 表示应用私有目录 filesDir/role_models/ 下的 VRM 文件；
 * - 空值表示使用内置默认人物（assets/role/portrait.vrm）。
 */
object RoleModelRefs {
    const val DIR = "role_models"

    private val SAFE_NAME = Regex("^[A-Za-z0-9._-]{1,128}\\.vrm$")

    fun isRef(ref: String?): Boolean {
        val value = ref?.trim().orEmpty()
        if (!value.startsWith("$DIR/")) return false
        val name = value.removePrefix("$DIR/")
        if (name.contains('/') || name.contains('\\')) return false
        return SAFE_NAME.matches(name)
    }

    /** 仅文件名（不含目录）；不是合法引用时返回 null。 */
    fun fileName(ref: String?): String? =
        if (isRef(ref)) ref!!.trim().removePrefix("$DIR/") else null
}
