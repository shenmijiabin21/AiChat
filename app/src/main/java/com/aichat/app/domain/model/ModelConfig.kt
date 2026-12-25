package com.aichat.app.domain.model

/**
 * 单个模型的能力与参数配置（按 providerId + modelId 唯一）。
 * 能力字段为 null 表示「未知」，不默认当作支持；未配置时按保守上限估算。
 */
data class ModelConfig(
    val providerId: String,
    val modelId: String,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsVision: Boolean? = null,
    val supportsReasoning: Boolean? = null,
    val supportsTools: Boolean? = null,
    val supportsStreaming: Boolean? = null,
    val updatedAt: Long = 0,
) {
    companion object {
        /** 图片消息发送门控：未明确配置支持视觉（null）时同样视为不支持。 */
        fun visionGate(config: ModelConfig?): VisionGate = when (config?.supportsVision) {
            true -> VisionGate.SUPPORTED
            false -> VisionGate.UNSUPPORTED
            null -> VisionGate.UNKNOWN
        }

        /** 未知上下文窗口时使用的保守值（适合多数本地网关/中小模型）。 */
        const val CONSERVATIVE_CONTEXT_WINDOW = 8192

        /** 未知最大输出时使用的保守预留。 */
        const val CONSERVATIVE_MAX_OUTPUT = 2048

        const val SAFETY_MARGIN = 512

        /** 动态请求预算 = 上下文窗口 - 输出预留 - 安全余量，并设置下限。 */
        fun requestBudget(config: ModelConfig?): Int {
            val window = config?.contextWindow?.takeIf { it > 0 } ?: CONSERVATIVE_CONTEXT_WINDOW
            val output = config?.maxOutputTokens?.takeIf { it > 0 } ?: CONSERVATIVE_MAX_OUTPUT
            return (window - output - SAFETY_MARGIN).coerceAtLeast(MIN_BUDGET)
        }

        const val MIN_BUDGET = 1024
    }
}

/** 模型视觉能力判定：未知能力不默认当作支持。 */
enum class VisionGate {
    SUPPORTED, UNKNOWN, UNSUPPORTED;

    fun allowsVision(): Boolean = this == SUPPORTED

    val label: String
        get() = when (this) {
            SUPPORTED -> "模型支持图片"
            UNKNOWN -> "未确认模型是否支持图片"
            UNSUPPORTED -> "当前模型不支持图片"
        }
}
