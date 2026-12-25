package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 消息附件（图片）：二进制只存私有目录文件，数据库仅保存元数据与相对路径，
 * 避免把整张 base64 长期写进 messages 表。发送请求时再按需读取并编码。
 */
@Entity(
    tableName = "attachments",
    indices = [Index(value = ["messageId"])],
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val mimeType: String,
    /** 应用私有目录下的相对路径："attachments/<文件名>"。 */
    val filePath: String,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    /** READY / MISSING（文件被清理或缺失）。 */
    val status: String = "READY",
    val createdAt: Long,
)
