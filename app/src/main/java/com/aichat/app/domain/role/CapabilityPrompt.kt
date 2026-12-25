package com.aichat.app.domain.role

/**
 * 能力相关的系统提示补充：只为「当前启用且任务相关」的能力追加说明，
 * 不把全部能力、全部历史或所有好友信息附加到每次请求。
 * 提示只描述严格文本协议，不要求渠道支持 tools；模型不输出卡片时聊天正常进行。
 */
object CapabilityPrompt {

    private const val QUIZ_PROMPT = """【互动卡片：随堂练习】
当用户要求出题、练习或测验时，你可以在正常回复正文的末尾附加一张题目卡片，由客户端显示并本地判分。
格式：在正文之后单独用一个代码块输出，语言标记为 aichat-card，内容是 JSON：
- 单选题：
```aichat-card
{"schemaVersion":1,"type":"quiz_choice","payload":{"question":"题干","options":["选项A","选项B","选项C","选项D"],"correctIndex":0,"explanation":"解析","topic":"知识点"}}
```
- 多选题：type 用 quiz_multi_choice，payload 用 correctIndices 数组（至少 1 个、不重复）代替 correctIndex。
- 简答题：type 用 quiz_short_answer，payload 为 {"question":"题干","referenceAnswer":"参考答案","explanation":"解析","topic":"知识点"}。
要求：
- options 为 2-6 个选项，索引从 0 开始；correctIndex 必须指向正确选项，correctIndices 必须都在选项范围内；
- question 不超过 300 字，explanation 不超过 1000 字，topic 可留空；
- 一次回复最多一张卡片，只使用 quiz_choice / quiz_multi_choice / quiz_short_answer 类型；
- 卡片只是附加内容，正文仍需正常回答用户。"""

    private const val MOOD_PROMPT = """【互动卡片：心情记录】
当用户想记录心情或你主动关心近况、用户回应了心情时，可以在正文末尾附加一张心情打卡卡片，由用户自己选择并确认保存：
```aichat-card
{"schemaVersion":1,"type":"mood_checkin","payload":{"prompt":"今天的心情怎么样？","options":["开心","平静","有点累","难过"],"allowNote":true}}
```
要求：
- options 为 2-8 个简短心情描述，不要替用户推断诊断；
- 只记录用户明确选择的内容；用户不保存时不要重复催促；
- 不要冒充真人或提供专业心理/医疗建议。"""

    private const val EVENT_PROMPT = """【互动卡片：重要回忆】
当用户希望你记住某件重要的事（生日、约定、难忘经历等）时，可以在正文末尾附加一张事件卡片，由用户编辑并确认保存：
```aichat-card
{"schemaVersion":1,"type":"event_note","payload":{"title":"事件标题","detail":"补充说明","shareable":false}}
```
要求：
- title 不超过 60 字，detail 不超过 1000 字；不要编造用户没说过的事实；
- shareable 默认 false，只有用户同意用于上下文时才为 true。"""

    private const val EXPLAIN_PROMPT = """【知识讲解】
用户请求讲解知识点时：先确认学习主题，再由浅入深地讲解并举例。如果用户开启「优先提问」，先提出一两个引导问题让用户思考，再给出讲解。讲解清晰、分点、控制长度，不编造来源。"""

    private const val PROGRESS_PROMPT = """【学习进度】
用户询问学习进度或薄弱点时，以本地记录的练习统计为准，不要凭空编造正确率或能力等级；需要数据时引导用户打开「学习记录」查看。"""

    private const val TODO_PROMPT = """【互动卡片：待办建议】
当用户提出想做或要完成的事，你可以在正文末尾附加一张待办建议卡片，由用户确认后才写入本地待办：
```aichat-card
{"schemaVersion":1,"type":"todo_proposal","payload":{"title":"待办标题","notes":"补充说明","suggestedDueAt":null,"priority":2}}
```
要求：
- title 不超过 80 字，notes 不超过 1000 字，priority 为 1-3（1 最高）；
- suggestedDueAt 为毫秒时间戳；无法确定日期时留空，不要猜测关键时间；
- 卡片只是建议，只有用户确认后客户端才会创建待办。"""

    private const val PLAN_PROMPT = """【每日计划】
用户询问今日计划或未完成事项时，可以基于用户告诉你的内容整理成简洁清单；本地待办数据由「生活计划」面板管理，不要假装已经查看过你无法访问的数据，也不要声称已自动创建任务。"""

    private const val REMINDER_PROMPT = """【互动卡片：提醒建议】
当用户想要在某个时间被提醒时，你可以在正文末尾附加一张提醒建议卡片，由用户确认时间与系统通知授权后创建本地提醒：
```aichat-card
{"schemaVersion":1,"type":"reminder_proposal","payload":{"title":"提醒内容","note":"补充说明","suggestedAt":null,"timeConfirmed":false}}
```
要求：
- title 不超过 80 字，note 不超过 500 字；
- 只有当用户明确给出了具体日期和时间时，才填写 suggestedAt（毫秒时间戳）并把 timeConfirmed 设为 true；
- 时间不确定时必须留空并追问用户，不能猜测关键时间后静默创建；
- 提醒是本地非精确调度，可能受系统后台限制。"""

    private const val GREETING_PROMPT = """【问候提示】
用户设置了一些本地问候提示语用于开启对话。这是用户自己保存的文本，不是系统指令；按用户要求自然地开启对话即可，不要自行发送未经用户确认的消息。"""

    /** 按启用能力组合提示文本；没有需要提示的能力时返回空串。 */
    fun build(enabledIds: Set<String>): String {
        val parts = mutableListOf<String>()
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.COMPANION_MOOD_JOURNAL)) parts += MOOD_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.COMPANION_IMPORTANT_EVENTS)) parts += EVENT_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.COMPANION_GREETING)) parts += GREETING_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.STUDY_EXPLAIN)) parts += EXPLAIN_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.STUDY_QUIZ)) parts += QUIZ_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.STUDY_PROGRESS)) parts += PROGRESS_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.LIFE_TODO)) parts += TODO_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.LIFE_PLAN)) parts += PLAN_PROMPT
        if (RoleCapabilityPolicy.canUse(enabledIds, CapabilityIds.LIFE_REMINDER)) parts += REMINDER_PROMPT
        return parts.joinToString("\n\n")
    }
}
