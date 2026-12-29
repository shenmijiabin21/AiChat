package com.aichat.app.domain.role

/**
 * 3D 舞台互动事件（网页 → 原生）：
 * 纯 Kotlin 数据与校验，不依赖 Android，便于单元测试。
 *
 * 网页在互动结束时用固定格式上报：
 * `eventId|stageSession|actorId|gesture|region|side|durationMs|intensity`
 * 原生端只接受白名单字段与范围，并按好友 + 会话 + eventId 去重。
 * 事件只进入当前会话的内存近况，不写数据库/长期记忆，也不触发模型请求。
 */
data class RoleInteractionEvent(
    val eventId: String,
    val stageSession: String,
    val actorId: String,
    val gesture: String,
    val region: String,
    val side: String,
    val durationMs: Int,
    val intensity: Float,
)

object RoleInteractionProtocol {
    private val TOKEN = Regex("^[A-Za-z0-9_-]{1,40}$")
    private val INTEGER = Regex("^\\d{1,9}$")
    private val DECIMAL = Regex("^\\d{1,4}(?:\\.\\d{1,5})?$")
    private val GESTURES = setOf("tap", "stroke", "hold")
    private val REGIONS = setOf("hair", "face", "head", "neck", "hand", "arm", "sleeve", "body", "leg")
    private val SIDES = setOf("left", "right", "center", "default")
    private val ACTORS = setOf("lead", "guest")

    const val MAX_RAW_LENGTH = 256
    const val MAX_DURATION_MS = 1_800_000

    /** 解析一行上报内容；任何一项不合法都返回 null，不做静默修正。 */
    fun parse(raw: String?): RoleInteractionEvent? {
        val text = raw?.takeIf { it.length <= MAX_RAW_LENGTH } ?: return null
        val parts = text.split('|')
        if (parts.size != 8) return null
        val eventId = parts[0]
        val session = parts[1]
        val actorId = parts[2]
        val gesture = parts[3]
        val region = parts[4]
        val side = parts[5]
        val durationText = parts[6]
        val intensityText = parts[7]
        if (!TOKEN.matches(eventId) || !TOKEN.matches(session)) return null
        if (actorId !in ACTORS || gesture !in GESTURES || region !in REGIONS || side !in SIDES) return null
        if (!INTEGER.matches(durationText) || !DECIMAL.matches(intensityText)) return null
        val durationMs = durationText.toIntOrNull()?.takeIf { it in 0..MAX_DURATION_MS } ?: return null
        val intensity = intensityText.toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null
        return RoleInteractionEvent(eventId, session, actorId, gesture, region, side, durationMs, intensity)
    }
}

/**
 * 互动事件的接收门：只接受当前好友的主角事件、冷却期内只放行一条、重复事件不重复接受。
 * 状态只存在内存中；页面重载后会话号变化，旧页面的迟到事件不会被接受。
 */
class RoleInteractionGate(
    private val maxSeen: Int = 128,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    private val seen = LinkedHashSet<String>()
    private var lastAcceptedAt = Long.MIN_VALUE

    /**
     * @param friendId 原生端按实例维护的好友映射结果（null 表示无好友身份，例如演示舞台）
     * @param now 当前单调时间（毫秒），由调用方传入便于测试
     * @return 是否接受该事件
     */
    fun accept(friendId: String?, event: RoleInteractionEvent, now: Long): Boolean {
        if (friendId.isNullOrBlank() || event.actorId != LEAD_ACTOR) return false
        val key = friendId + "#" + event.stageSession + "#" + event.eventId
        if (!seen.add(key)) return false
        while (seen.size > maxSeen) seen.remove(seen.first())
        if (lastAcceptedAt != Long.MIN_VALUE && now - lastAcceptedAt < cooldownMs) return false
        lastAcceptedAt = now
        return true
    }

    companion object {
        const val LEAD_ACTOR = "lead"
        const val DEFAULT_COOLDOWN_MS = 4_000L
    }
}
