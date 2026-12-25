package com.aichat.app.domain.role

import com.aichat.app.domain.card.CardProtocol
import com.aichat.app.domain.card.CardStates
import com.aichat.app.domain.card.MessageCard
import com.aichat.app.domain.model.Message
import com.aichat.app.domain.model.MessageStatus

/** 卡片当前是否允许执行动作；只读时给出可展示的原因。 */
sealed interface CardGate {
    data object Actionable : CardGate
    data class ReadOnly(val reason: String) : CardGate
}

/**
 * 角色能力门控（纯逻辑）：
 * - 始终启用能力（core.chat）不可关闭；
 * - 规划中能力即使被写入启用状态也视为未启用；
 * - 关闭能力后入口隐藏、相关卡片只读，不删除已有数据；
 * - 卡片动作还要求来源消息仍为活跃版本且已完成。
 */
object RoleCapabilityPolicy {

    /** 既有好友（尚无能力配置记录）默认保持原有行为：聊天 + 长期记忆。 */
    fun legacyEnabled(): Set<String> = setOf(CapabilityIds.CORE_CHAT, CapabilityIds.CORE_MEMORY)

    /** 规范化启用集合：补上始终启用能力，去掉未知/规划中能力。 */
    fun effective(enabled: Set<String>): Set<String> {
        val allowed = RoleCapabilityRegistry.available.map { it.id }.toSet()
        return enabled.filter { it in allowed }.toSet() + RoleCapabilityRegistry.alwaysEnabledIds()
    }

    fun canUse(enabled: Set<String>, capabilityId: String): Boolean {
        val spec = RoleCapabilityRegistry.spec(capabilityId) ?: return false
        if (spec.status != CapabilityStatus.AVAILABLE) return false
        if (spec.alwaysEnabled) return true
        return capabilityId in enabled
    }

    /** 允许生成并渲染的卡片类型：仅来自当前启用且已实现的能力。 */
    fun allowedCardTypes(enabled: Set<String>): Set<String> = RoleCapabilityRegistry.cardTypesFor(effective(enabled))

    /** 是否允许把长期记忆带入上下文。 */
    fun canInjectMemories(enabled: Set<String>): Boolean = canUse(enabled, CapabilityIds.CORE_MEMORY)

    /**
     * 判断一张已持久化卡片的可操作状态。
     * 旧版本消息（非活跃版本）、未完成消息、来源消息缺失、能力已关闭或卡片已处理时均为只读。
     */
    fun cardGate(card: MessageCard, message: Message?, enabled: Set<String>): CardGate {
        if (message == null) return CardGate.ReadOnly("卡片来源消息已删除")
        if (!message.activeVersion) return CardGate.ReadOnly("旧版本消息的卡片不可操作")
        if (message.status != MessageStatus.COMPLETE) return CardGate.ReadOnly("消息未完成，卡片不可操作")
        val spec = RoleCapabilityRegistry.specForCardType(card.type)
            ?: return CardGate.ReadOnly("不支持的卡片类型，仅保留数据")
        if (!canUse(enabled, spec.id)) return CardGate.ReadOnly("已关闭「${spec.title}」，卡片仅可查看")
        if (card.schemaVersion > CardProtocol.SCHEMA_VERSION) return CardGate.ReadOnly("卡片版本过新，请升级应用")
        if (card.state != CardStates.PENDING) return CardGate.ReadOnly("卡片已处理")
        return CardGate.Actionable
    }
}
