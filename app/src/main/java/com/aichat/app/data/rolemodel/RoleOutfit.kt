package com.aichat.app.data.rolemodel

/**
 * 内置人物的单品衣柜（v0.9.2）：
 * - 单品 ID 与 app/src/main/assets/role/wardrobe.js 中的视觉参数一一对应；
 * - 键格式为「top|bottom|shoes」，数据库、备份和网页命令都只使用 [sanitize] 产出的规范键；
 * - 只有内置模型带 Tops_ / Bottoms_ / Shoes_ 材质，导入的 VRM 保留原装造型。
 */
object RoleOutfit {
    data class Item(val id: String, val label: String)

    data class Group(val slot: String, val label: String, val items: List<Item>)

    val groups: List<Group> = listOf(
        Group(
            slot = "top",
            label = "上衣",
            items = listOf(
                Item("top-cream", "奶油针织"),
                Item("top-sailor", "海蓝水手"),
                Item("top-ink", "墨色毛衣"),
            ),
        ),
        Group(
            slot = "bottom",
            label = "下装",
            items = listOf(
                Item("bottom-slate", "原色短裙"),
                Item("bottom-plum", "梅紫短裙"),
            ),
        ),
        Group(
            slot = "shoes",
            label = "鞋",
            items = listOf(
                Item("shoes-cocoa", "原色皮鞋"),
                Item("shoes-ivory", "象牙便鞋"),
            ),
        ),
    )

    /** 默认穿搭键：每个槽位的第一件单品，与应用打开时的内置人物外观一致。 */
    val DEFAULT: String = groups.joinToString("|") { it.items.first().id }

    /** 规范化任意键：缺失、超长或未知槽位回退默认单品，输出固定槽位顺序的紧凑键。 */
    fun sanitize(raw: String?): String {
        if (raw == null || raw.length > 128) return DEFAULT
        val parts = raw.split('|')
        return groups.joinToString("|") { group ->
            group.items.firstOrNull { it.id in parts }?.id ?: group.items.first().id
        }
    }

    /** 是否为规范键：原生端拒绝把未知值或乱序键发给场景，避免把脏数据当预览保存。 */
    fun isCanonical(raw: String?): Boolean = raw != null && raw == sanitize(raw)

    fun idsBySlot(key: String): Map<String, String> {
        val parts = sanitize(key).split('|')
        return groups.mapIndexed { index, group -> group.slot to parts[index] }.toMap()
    }

    /** 只替换一个槽位的单品；未知槽位或不属于该槽位的 ID 原样返回规范化后的键。 */
    fun withItem(key: String, slot: String, itemId: String): String {
        val group = groups.firstOrNull { it.slot == slot } ?: return sanitize(key)
        if (group.items.none { it.id == itemId }) return sanitize(key)
        val current = idsBySlot(key).toMutableMap()
        current[slot] = itemId
        return groups.joinToString("|") { current[it.slot] ?: it.items.first().id }
    }
}
