package com.aichat.app.domain.prompt

import com.aichat.app.data.local.AttachmentEntity
import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ChatRole
import com.aichat.app.domain.model.ContentPart
import java.util.Base64
import java.util.Locale

/**
 * 把消息正文与图片附件组装成发送给模型的 ChatMessage：
 * - 纯文本消息与旧格式一致（单个 Text 块）；
 * - 带图片时按「文本 + 图片块」组合；base64 在发送请求时才编码，不长期存数据库。
 * - 历史图片是否参与上下文由 includeHistoryImages 控制，用户可选择只在当前消息附带图片。
 */
object MessageContentCodec {

    /** 单张图片在上下文预算中的粗略 Token 成本：按固定 768 计，避免长图撑爆小窗口模型。 */
    const val IMAGE_TOKEN_COST = TokenEstimator.IMAGE_TOKEN_COST

    data class AttachmentBytes(
        val mimeType: String,
        val path: String,
        val bytes: ByteArray?,
    )

    fun build(
        role: ChatRole,
        text: String,
        attachments: List<AttachmentBytes>,
        includeImages: Boolean,
    ): ChatMessage {
        if (!includeImages || attachments.isEmpty()) {
            return ChatMessage.text(role, text)
        }
        val parts = mutableListOf<ContentPart>()
        if (text.isNotEmpty()) parts += ContentPart.Text(text)
        attachments.forEach { attachment ->
            val bytes = attachment.bytes ?: return@forEach
            if (bytes.isEmpty()) return@forEach
            parts += ContentPart.Image(attachment.mimeType, encodeBase64(bytes))
        }
        if (parts.none { it is ContentPart.Image }) return ChatMessage.text(role, text)
        if (parts.none { it is ContentPart.Text }) parts += ContentPart.Text(" ") // 纯图消息保留一个空文本块，兼容要求非空 content 的渠道
        return ChatMessage(role, parts)
    }

    fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    /** 估算一条消息的 Token 成本：文本按常规估算 + 每张图片固定成本。 */
    fun estimateTokens(message: ChatMessage): Int =
        TokenEstimator.estimate(message) + message.parts.count { it is ContentPart.Image } * IMAGE_TOKEN_COST

    /** 附件状态是否可用于发送：文件被清理/缺失时跳过，不阻断整条消息。 */
    fun isUsable(attachment: AttachmentEntity, bytes: ByteArray?): Boolean =
        attachment.status == "READY" && bytes != null && bytes.isNotEmpty()

    fun mimeForPath(path: String): String = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
}
