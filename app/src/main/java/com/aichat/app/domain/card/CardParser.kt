package com.aichat.app.domain.card

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * 从模型回复文本中提取受控卡片：
 * - 只识别标记为 ```aichat-card 的代码块（严格文本协议，不依赖 tools）；
 * - 无论卡片是否合法，都会把该代码块从展示正文中移除，避免原始 JSON 干扰阅读；
 * - 每条回复最多一张卡片；多条、未闭合、JSON 错误、字段非法、类型未启用时均不生成卡片并记录原因，
 *   聊天仍以普通文本正常显示（降级）。
 */
object CardParser {

    private val blockRegex = Regex(
        "```[ \\t]*" + Regex.escape(CardProtocol.FENCE_LABEL) + "[ \\t]*\\r?\\n([\\s\\S]*?)```",
        RegexOption.IGNORE_CASE,
    )

    private val openFenceRegex = Regex(
        "```[ \\t]*" + Regex.escape(CardProtocol.FENCE_LABEL) + "[ \\t]*(?:\\r?\\n|$)",
        RegexOption.IGNORE_CASE,
    )

    data class CardExtraction(
        val cleanText: String,
        val card: ValidatedCard?,
        val error: String?,
    )

    /** 去掉所有 aichat-card 代码块（含未闭合的尾部块），用于流式预览与朗读。 */
    fun stripBlocks(text: String): String {
        if (!text.contains(CardProtocol.FENCE_LABEL, ignoreCase = true)) return text
        var clean = blockRegex.replace(text, "")
        val open = openFenceRegex.find(clean)
        if (open != null) clean = clean.substring(0, open.range.first)
        return clean.trimEnd()
    }

    fun extract(text: String, allowedTypes: Set<String>): CardExtraction {
        if (!text.contains(CardProtocol.FENCE_LABEL, ignoreCase = true)) {
            return CardExtraction(cleanText = text, card = null, error = null)
        }
        val matches = blockRegex.findAll(text).toList()
        val openFence = openFenceRegex.find(blockRegex.replace(text, ""))
        var cleanText = blockRegex.replace(text, "").let { withoutClosed ->
            if (openFence != null) withoutClosed.substring(0, openFence.range.first) else withoutClosed
        }.trimEnd()

        if (matches.isEmpty() || openFence != null) {
            return CardExtraction(cleanText = cleanText, card = null, error = "卡片代码块未完整闭合，已按普通文本显示")
        }
        if (matches.size > CardProtocol.MAX_CARDS_PER_MESSAGE) {
            return CardExtraction(cleanText = cleanText, card = null, error = "一条回复最多包含一张卡片")
        }
        val body = matches.first().groupValues[1].trim()
        if (body.isEmpty()) return CardExtraction(cleanText = cleanText, card = null, error = "卡片内容为空")
        if (body.length > CardProtocol.MAX_PAYLOAD_CHARS * 2) {
            return CardExtraction(cleanText = cleanText, card = null, error = "卡片内容过大")
        }
        val root = runCatching { CardCodec.json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            ?: return CardExtraction(cleanText = cleanText, card = null, error = "卡片 JSON 无法解析")
        val type = (root["type"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
        val schemaVersion = (root["schemaVersion"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull
            ?: CardProtocol.SCHEMA_VERSION
        val payload = root["payload"]
        return when (val validation = CardValidator.validate(type, schemaVersion, payload, allowedTypes)) {
            is CardValidation.Valid -> CardExtraction(cleanText = cleanText, card = validation.card, error = null)
            is CardValidation.Invalid -> CardExtraction(cleanText = cleanText, card = null, error = validation.reason)
        }
    }
}
