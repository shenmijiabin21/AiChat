package com.aichat.app.domain.role

/** 能力在当前版本的实现状态：规划中的能力不会展示入口、不会触发模型调用，也不能被开启。 */
enum class CapabilityStatus(val label: String) {
    AVAILABLE("可用"),
    PLANNED("规划中"),
}

enum class CapabilityCategory(val label: String) {
    CORE("基础"),
    COMPANION("陪伴"),
    STUDY("学习"),
    LIFE("生活"),
}

/** 稳定的能力 ID：新增能力只追加，不复用或修改已有 ID。 */
object CapabilityIds {
    const val CORE_CHAT = "core.chat"
    const val CORE_MEMORY = "core.memory"
    const val COMPANION_MOOD_JOURNAL = "companion.mood_journal"
    const val COMPANION_IMPORTANT_EVENTS = "companion.important_events"
    const val COMPANION_GREETING = "companion.greeting"
    const val STUDY_EXPLAIN = "study.explain"
    const val STUDY_QUIZ = "study.quiz"
    const val STUDY_PROGRESS = "study.progress"
    const val LIFE_TODO = "life.todo"
    const val LIFE_PLAN = "life.plan"
    const val LIFE_REMINDER = "life.reminder"
}

/**
 * 角色能力定义（客户端静态注册，不由模型注册或动态加载）：
 * - [cardTypes] 该能力允许模型在聊天中生成的结构化卡片类型；
 * - [configKeys] 预留的配置项说明（v0.5.0 尚未有可调参数）；
 * - [alwaysEnabled] 基础能力（聊天）始终启用，不可关闭；
 * - [defaultEnabled] 未显式配置时的默认值；既有好友未配置时按 [RoleCapabilityPolicy.legacyEnabled] 处理。
 */
data class CapabilitySpec(
    val id: String,
    val title: String,
    val description: String,
    val category: CapabilityCategory,
    val status: CapabilityStatus,
    val version: Int = 1,
    val alwaysEnabled: Boolean = false,
    val defaultEnabled: Boolean = false,
    val cardTypes: List<String> = emptyList(),
    val configKeys: List<String> = emptyList(),
)
