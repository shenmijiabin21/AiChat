package com.aichat.app.domain.prompt

import com.aichat.app.domain.model.ChatMessage

/** 启发式 Token 估算：中文约 1 字 1 token，英文约 4 字符 1 token。 */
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

    fun estimate(message: ChatMessage): Int = estimate(message.text) + MESSAGE_OVERHEAD

    fun estimate(messages: List<ChatMessage>): Int = messages.sumOf { estimate(it) }

    const val MESSAGE_OVERHEAD = 4
}
