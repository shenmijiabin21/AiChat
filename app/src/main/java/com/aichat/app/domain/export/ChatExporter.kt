package com.aichat.app.domain.export

import com.aichat.app.data.local.MessageEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 会话导出格式：Markdown（带标题层级/说话人）或纯 TXT。纯逻辑、便于单测。 */
object ChatExporter {

    enum class Format(val ext: String) { MARKDOWN("md"), TEXT("txt") }

    /**
     * @param title 会话标题
     * @param friendName 私聊好友名；群聊为空
     * @param groupMembers 群成员名（按消息 senderFriendId 匹配）；私聊为空
     * @param messages 需要导出的消息（已过滤为活跃版本）
     * @param userName 用户显示名
     */
    fun export(
        format: Format,
        title: String,
        friendName: String?,
        groupMembers: Map<String, String>,
        messages: List<MessageEntity>,
        userName: String,
        exportedAt: Long = System.currentTimeMillis(),
    ): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(exportedAt))
        return buildString {
            if (format == Format.MARKDOWN) {
                append("# ").append(title).append("\n\n")
                append("> 导出时间：").append(time).append(" · 共 ").append(messages.size).append(" 条消息\n\n")
            } else {
                append(title).append("\n")
                append("导出时间：").append(time).append(" · 共 ").append(messages.size).append(" 条消息\n")
                append("=".repeat(40)).append("\n\n")
            }
            messages.forEach { message ->
                val sender = senderName(message, friendName, groupMembers, userName)
                val clock = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(message.createdAt))
                if (format == Format.MARKDOWN) {
                    append("### ").append(sender).append(" · ").append(clock).append("\n\n")
                    if (!message.reasoningContent.isNullOrBlank()) {
                        append("> 思考：").append(message.reasoningContent.replace("\n", "\n> ")).append("\n\n")
                    }
                    append(message.content.trim())
                    if (message.contentType == "IMAGE" || message.contentType == "MIXED") {
                        if (message.content.isNotBlank()) append("\n\n")
                        append("*[图片消息]*")
                    }
                    append("\n\n")
                    if (message.status == "STOPPED") append("*（已停止生成）*\n\n")
                    if (message.status == "ERROR") append("*（生成失败：").append(message.errorMessage ?: "未知错误").append("）*\n\n")
                } else {
                    append("[").append(clock).append("] ").append(sender).append("：\n")
                    append(message.content.trim())
                    if (message.contentType == "IMAGE" || message.contentType == "MIXED") {
                        if (message.content.isNotBlank()) append("\n")
                        append("[图片消息]")
                    }
                    append("\n")
                    if (message.status == "STOPPED") append("（已停止生成）\n")
                    if (message.status == "ERROR") append("（生成失败：").append(message.errorMessage ?: "未知错误").append("）\n")
                    append("\n")
                }
            }
        }
    }

    private fun senderName(
        message: MessageEntity,
        friendName: String?,
        groupMembers: Map<String, String>,
        userName: String,
    ): String = when (message.senderType) {
        "USER" -> userName.ifBlank { "用户" }
        "FRIEND" -> {
            if (!friendName.isNullOrBlank()) friendName
            else message.senderFriendId?.let { groupMembers[it] } ?: "AI 好友"
        }
        else -> "系统"
    }

    /** 建议的文件名（去掉路径非法字符）。 */
    fun suggestedFileName(title: String, format: Format): String {
        val safe = title.trim().map { ch ->
            if (ch in "\\/:*?\"<>|" || ch.isWhitespace()) '_' else ch
        }.joinToString("").trim('_').ifBlank { "chat" }.take(40)
        return "$safe.${format.ext}"
    }

    /** 导出消息过滤：排除进行中的占位，保留已生成内容（包括被停止/失败的部分）以及纯图片消息。 */
    fun exportableMessages(messages: List<MessageEntity>): List<MessageEntity> =
        messages.filter { it.activeVersion && it.status != "STREAMING" && (it.content.isNotBlank() || it.status == "ERROR" || it.contentType == "IMAGE") }
}
