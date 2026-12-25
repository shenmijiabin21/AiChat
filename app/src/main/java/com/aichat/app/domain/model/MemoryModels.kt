package com.aichat.app.domain.model

enum class MemorySource(val label: String) {
    COMPRESSION("上下文压缩"),
    DELETED_CHAT("删除聊天记录"),
    MANUAL("手动添加");

    companion object {
        fun fromName(value: String): MemorySource =
            entries.firstOrNull { it.name == value } ?: MANUAL
    }
}

enum class MemoryScope(val label: String) {
    FRIEND("好友独立"),
    GLOBAL("全局"),
}

data class Memory(
    val id: String,
    val friendId: String,
    val content: String,
    val source: MemorySource,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    /** 重要度 1–5，越大越优先召回。 */
    val importance: Int = 3,
    val lastUsedAt: Long? = null,
    val useCount: Int = 0,
    val scope: MemoryScope = MemoryScope.FRIEND,
)
