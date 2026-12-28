package com.aichat.app.domain.prompt

/**
 * 系统提示的分段表示（P6-01）：
 * 把「人设 + 记忆 + 摘要 + 角色本轮资料 + 能力协议」拆成带优先级与可截断标记的段落，
 * 让私聊与群聊在预算不足时按「身份 > 当前问题 > 必要事实 > 表达/性格 > 环境/背景 > 摘要/协议」的顺序取舍，
 * 而不是把整段系统提示从尾部一刀截断（那样会先丢掉后面的记忆、进度或卡片协议）。
 */
enum class PromptSectionKind(
    /** 数值越小越优先保留。 */
    val priority: Int,
    /** 超预算时是否允许整体省略。 */
    val droppable: Boolean,
    /** 超预算时是否允许截断到剩余预算（false 表示要么完整保留要么省略）。 */
    val truncatable: Boolean,
) {
    /** 稳定身份：称呼、能力边界、角色核心人设（必须保留）。 */
    IDENTITY(0, droppable = false, truncatable = true),
    /** 早期摘要（有用但可让位给当前资料）。 */
    SUMMARY(7, droppable = true, truncatable = true),
    /** 长期记忆（可截断，按条再裁）。 */
    MEMORY(4, droppable = true, truncatable = true),
    /** 本轮资料：事件、方案、待办、学习进度等（本轮必要事实，靠前）。 */
    RUNTIME_FACTS(2, droppable = true, truncatable = true),
    /** 表达习惯：称呼、风格、示例（可截断）。 */
    EXPRESSION(5, droppable = true, truncatable = true),
    /** 性格与关系：倾向、情境、关系模式（可截断）。 */
    PERSONALITY(6, droppable = true, truncatable = true),
    /** 环境与背景：世界观、经历、生活目标（较长，靠后可截断）。 */
    BACKGROUND(8, droppable = true, truncatable = true),
    /** 能力协议：卡片 JSON 格式等（不能从中间截断，要么完整要么省略）。 */
    CAPABILITY_PROTOCOL(9, droppable = true, truncatable = false),
    /** 群聊说明（群聊时使用）。 */
    GROUP_CONTEXT(3, droppable = true, truncatable = true),
    /** 附加说明（试聊等，靠后）。 */
    NOTE(10, droppable = true, truncatable = true),
}

data class PromptSection(
    val kind: PromptSectionKind,
    val text: String,
) {
    val isBlank: Boolean get() = text.isBlank()
}

/** 把分段按预算编译为最终系统提示（纯逻辑）。 */
object SystemPromptCompiler {

    /** 以给定 token 预算编译系统提示文本，返回保留的文本与是否发生截断/省略。 */
    fun compile(
        sections: List<PromptSection>,
        budgetTokens: Int,
        separator: String = "\n\n",
    ): CompiledPrompt {
        val usable = sections.filter { !it.isBlank }
        if (usable.isEmpty()) return CompiledPrompt("", shortened = false, dropped = emptyList())
        val sepTokens = TokenEstimator.estimate(separator)
        val fullCost = usable.sumOf { TokenEstimator.estimate(it.text) } + sepTokens * (usable.size - 1)
        if (fullCost <= budgetTokens) {
            return CompiledPrompt(usable.joinToString(separator) { it.text }, shortened = false, dropped = emptyList())
        }
        // 按优先级从高到低依次纳入；同优先级保持原顺序。
        // 单个超长段落（尤其是身份/背景）最多占用预算的 IDENTITY_CAP 份额，
        // 把剩余预算留给后面的必要段落，避免一个段落吃光整份系统提示。
        val ordered = usable.withIndex().sortedWith(compareBy<IndexedValue<PromptSection>> { it.value.kind.priority }.thenBy { it.index })
        val kept = mutableListOf<IndexedValue<PromptSection>>()
        var remaining = budgetTokens
        val dropped = mutableListOf<PromptSectionKind>()
        for ((pos, item) in ordered.withIndex()) {
            val section = item.value
            val cost = TokenEstimator.estimate(section.text) + sepTokens
            if (cost <= remaining) {
                kept += item
                remaining -= cost
                continue
            }
            val laterNeeded = ordered.drop(pos + 1).count { !it.value.isBlank }
            val reserved = (laterNeeded * (MIN_SECTION_TOKENS + sepTokens)).coerceAtMost(budgetTokens / 2)
            val cap = (remaining - reserved).coerceAtLeast(0)
            if (section.kind.truncatable && cap > MIN_SECTION_TOKENS + sepTokens) {
                val allowed = cap - sepTokens
                val cut = ContextBuilder.truncateText(section.text, allowed)
                if (TokenEstimator.estimate(cut) <= allowed && cut.isNotBlank()) {
                    kept += IndexedValue(item.index, section.copy(text = cut))
                    remaining -= TokenEstimator.estimate(cut) + sepTokens
                    continue
                }
            }
            if (section.kind.droppable) dropped += section.kind
        }
        // 恢复原顺序输出。
        val text = kept.sortedBy { it.index }.joinToString(separator) { it.value.text }
        return CompiledPrompt(text, shortened = true, dropped = dropped.distinct())
    }

    private const val MIN_SECTION_TOKENS = 32
}

data class CompiledPrompt(
    val text: String,
    val shortened: Boolean,
    val dropped: List<PromptSectionKind>,
    /** 编译时按实际用的段落估算的 token（供调用方复核预算）。 */
) {
    val tokens: Int get() = TokenEstimator.estimate(text)
}
