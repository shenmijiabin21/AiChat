package com.aichat.app.domain.prompt

import com.aichat.app.domain.model.ChatMessage
import com.aichat.app.domain.model.ContentPart

/** 启发式 Token 估算：中文约 1 字 1 token，英文约 4 字符 1 token；图片按固定成本估算。 */
object TokenEstimator {

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            if (ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF || ch.code in 0xF900..0xFAFF) {
                cjk++
            } else {
                other++
            }
        }
        return cjk + (other + 3) / 4
    }

    fun estimate(message: ChatMessage): Int {
        val images = message.parts.count { it is ContentPart.Image }
        return estimate(message.text) + MESSAGE_OVERHEAD + images * IMAGE_TOKEN_COST
    }

    fun estimate(messages: List<ChatMessage>): Int = messages.sumOf { estimate(it) }

    const val MESSAGE_OVERHEAD = 4

    /** 单张图片在上下文预算中的粗略 Token 成本（保守固定值，避免长图撑爆小窗口模型）。 */
    const val IMAGE_TOKEN_COST = 768
}
