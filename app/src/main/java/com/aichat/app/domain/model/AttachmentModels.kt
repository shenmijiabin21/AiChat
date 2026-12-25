package com.aichat.app.domain.model

/** 消息内容类型：纯文本、纯图片、图文混合。 */
enum class MessageContentType {
    TEXT, IMAGE, MIXED;

    companion object {
        fun fromName(value: String): MessageContentType =
            entries.firstOrNull { it.name == value } ?: TEXT

        fun of(text: String, attachmentCount: Int): MessageContentType = when {
            attachmentCount <= 0 -> TEXT
            text.isBlank() -> IMAGE
            else -> MIXED
        }
    }
}

data class MessageAttachment(
    val id: String,
    val messageId: String,
    val mimeType: String,
    /** 私有目录相对路径："attachments/<文件名>"。 */
    val filePath: String,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    val status: String = "READY",
)

/** 待发送（已保存到私有目录、尚未关联消息）的图片附件。 */
data class PendingAttachment(
    val id: String,
    val mimeType: String,
    val filePath: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
)
