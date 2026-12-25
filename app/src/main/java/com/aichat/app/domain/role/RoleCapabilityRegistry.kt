package com.aichat.app.domain.role

import com.aichat.app.domain.card.CardProtocol

/**
 * 内置能力静态注册表：可用能力、规划中能力与卡片类型到能力的映射。
 * 不读取数据库、不依赖 Android，便于单元测试与模板/编辑页/聊天页共用。
 */
object RoleCapabilityRegistry {

    val specs: List<CapabilitySpec> = listOf(
        CapabilitySpec(
            id = CapabilityIds.CORE_CHAT,
            title = "日常聊天",
            description = "私聊、群聊与流式回复，所有角色始终具备。",
            category = CapabilityCategory.CORE,
            status = CapabilityStatus.AVAILABLE,
            alwaysEnabled = true,
            defaultEnabled = true,
        ),
        CapabilitySpec(
            id = CapabilityIds.CORE_MEMORY,
            title = "长期记忆",
            description = "按相关度把已启用的记忆带入对话上下文；关闭后不再注入，已有记忆保留。",
            category = CapabilityCategory.CORE,
            status = CapabilityStatus.AVAILABLE,
            defaultEnabled = true,
        ),
        CapabilitySpec(
            id = CapabilityIds.COMPANION_MOOD_JOURNAL,
            title = "心情记录",
            description = "在聊天中记录用户确认的心情日记，按日期查看、修改和删除。",
            category = CapabilityCategory.COMPANION,
            status = CapabilityStatus.AVAILABLE,
            cardTypes = listOf(CardProtocol.TYPE_MOOD_CHECKIN),
        ),
        CapabilitySpec(
            id = CapabilityIds.COMPANION_IMPORTANT_EVENTS,
            title = "重要回忆",
            description = "保存用户确认的重要事件与回忆，可逐条选择是否允许进入上下文。",
            category = CapabilityCategory.COMPANION,
            status = CapabilityStatus.AVAILABLE,
            cardTypes = listOf(CardProtocol.TYPE_EVENT_NOTE),
        ),
        CapabilitySpec(
            id = CapabilityIds.COMPANION_GREETING,
            title = "主动问候",
            description = "用户自行设置的本地问候提示语，可一键填入输入框；不自动发消息，不调用模型。",
            category = CapabilityCategory.COMPANION,
            status = CapabilityStatus.AVAILABLE,
        ),
        CapabilitySpec(
            id = CapabilityIds.STUDY_EXPLAIN,
            title = "知识讲解",
            description = "按主题讲解知识点与启发提问，优先让用户自己思考后再给答案。",
            category = CapabilityCategory.STUDY,
            status = CapabilityStatus.AVAILABLE,
        ),
        CapabilitySpec(
            id = CapabilityIds.STUDY_QUIZ,
            title = "随堂练习",
            description = "在聊天中生成单选、多选、简答题卡片，本地判分并记录本次答题结果。",
            category = CapabilityCategory.STUDY,
            status = CapabilityStatus.AVAILABLE,
            cardTypes = listOf(CardProtocol.TYPE_QUIZ_CHOICE, CardProtocol.TYPE_QUIZ_MULTI_CHOICE, CardProtocol.TYPE_QUIZ_SHORT_ANSWER),
        ),
        CapabilitySpec(
            id = CapabilityIds.STUDY_PROGRESS,
            title = "学习进度",
            description = "按主题统计练习记录、正确率与薄弱点，数据可查看和删除。",
            category = CapabilityCategory.STUDY,
            status = CapabilityStatus.AVAILABLE,
        ),
        CapabilitySpec(
            id = CapabilityIds.LIFE_TODO,
            title = "待办清单",
            description = "从聊天建议任务，用户确认后保存为本地待办，可勾选完成、编辑和归档。",
            category = CapabilityCategory.LIFE,
            status = CapabilityStatus.AVAILABLE,
            cardTypes = listOf(CardProtocol.TYPE_TODO_PROPOSAL),
        ),
        CapabilitySpec(
            id = CapabilityIds.LIFE_PLAN,
            title = "每日计划",
            description = "查看今日待办与未完成事项，把模糊想法整理成清晰计划。",
            category = CapabilityCategory.LIFE,
            status = CapabilityStatus.AVAILABLE,
        ),
        CapabilitySpec(
            id = CapabilityIds.LIFE_REMINDER,
            title = "本地提醒",
            description = "用户确认日期时间与通知授权后创建本地提醒（非精确闹钟，受系统后台限制）。",
            category = CapabilityCategory.LIFE,
            status = CapabilityStatus.AVAILABLE,
            cardTypes = listOf(CardProtocol.TYPE_REMINDER_PROPOSAL),
        ),
    )

    private val byId: Map<String, CapabilitySpec> = specs.associateBy { it.id }

    val available: List<CapabilitySpec> = specs.filter { it.status == CapabilityStatus.AVAILABLE }

    val planned: List<CapabilitySpec> = specs.filter { it.status == CapabilityStatus.PLANNED }

    fun spec(id: String): CapabilitySpec? = byId[id]

    fun alwaysEnabledIds(): Set<String> = specs.filter { it.alwaysEnabled }.map { it.id }.toSet()

    /** 卡片类型归属的能力；未知类型返回 null（按无效卡片降级）。 */
    fun specForCardType(cardType: String): CapabilitySpec? =
        specs.firstOrNull { cardType in it.cardTypes }

    /** 已启用能力允许生成的卡片类型集合；规划中能力不参与。 */
    fun cardTypesFor(enabledIds: Set<String>): Set<String> =
        specs.asSequence()
            .filter { it.status == CapabilityStatus.AVAILABLE }
            .filter { RoleCapabilityPolicy.canUse(enabledIds, it.id) }
            .flatMap { it.cardTypes.asSequence() }
            .toSet()

    /** 模板默认开启的能力：只包含当前可用能力，规划中能力不写入启用集合。 */
    fun defaultEnabledForTemplate(templateId: String?): Set<String> {
        val template = RoleTemplateRegistry.find(templateId) ?: return RoleCapabilityPolicy.legacyEnabled()
        val availableIds = available.map { it.id }.toSet()
        return RoleCapabilityPolicy.effective(template.capabilities.filter { it in availableIds }.toSet())
    }
}
