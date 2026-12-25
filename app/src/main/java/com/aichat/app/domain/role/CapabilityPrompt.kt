package com.aichat.app.domain.role

/**
 * 能力相关的系统提示补充：只为「当前启用且任务相关」的能力追加说明，
 * 不把全部能力、全部历史或所有好友信息附加到每次请求。
 */
object CapabilityPrompt {

    private const val QUIZ_PROMPT = """【互动卡片：随堂练习】
当用户要求出题、练习或测验时，你可以在正常回复正文的末尾附加一张选择题卡片，由客户端显示并本地判分。
格式：在正文之后单独用一个代码块输出，语言标记为 aichat-card，内容是 JSON：
```aichat-card
{"schemaVersion":1,"type":"quiz_choice","payload":{"question":"题干","options":["选项A","选项B","选项C","选项D"],"correctIndex":0,"explanation":"解析","topic":"知识点"}}
```
要求：
- options 为 2-6 个选项，correctIndex 从 0 开始且必须指向正确选项；
- question 不超过 300 字，explanation 不超过 1000 字，topic 可留空；
- 一次回复最多一张卡片，只使用 quiz_choice 类型，不要输出其他卡片类型；
- 卡片只是附加内容，正文仍需正常回答用户。"""

    /** 按启用能力组合提示文本；没有需要提示的能力时返回空串。 */
    fun build(enabledIds: Set<String>): String {
        val parts = mutableListOf<String>()
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.STUDY_QUIZ)) {
            parts += QUIZ_PROMPT
        }
        return parts.joinToString("\n\n")
    }
}
