package com.aichat.app.domain.prompt

/** 解析模型输出的记忆列表：去项目符号、去引号、过滤「无」、去重并限量。 */
object MemoryParser {
    const val MAX_MEMORIES_PER_EXTRACT = 6

    fun parse(raw: String): List<String> {
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { it.removePrefix("- ").removePrefix("* ").removePrefix("• ").trim() }
            .filter { it.isNotBlank() && it != "无" && it != "无。" }
            .map { it.trim('"', '“', '”', '\'') }
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_MEMORIES_PER_EXTRACT)
            .toList()
    }
}
