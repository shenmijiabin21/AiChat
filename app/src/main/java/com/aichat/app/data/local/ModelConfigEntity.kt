package com.aichat.app.data.local

import androidx.room.Entity

/**
 * 单个模型的能力与参数配置，按「渠道 + 模型名」唯一。
 * 能力字段用可空布尔表示：null = 未知（不承诺支持），true/false = 用户明确配置。
 */
@Entity(
    tableName = "model_configs",
    primaryKeys = ["providerId", "modelId"],
)
data class ModelConfigEntity(
    val providerId: String,
    val modelId: String,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsVision: Boolean? = null,
    val supportsReasoning: Boolean? = null,
    val supportsTools: Boolean? = null,
    val supportsStreaming: Boolean? = null,
    val updatedAt: Long = 0,
)
