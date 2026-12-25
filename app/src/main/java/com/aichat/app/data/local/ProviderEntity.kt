package com.aichat.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val type: String,
    val name: String,
    val baseUrl: String,
    val modelIds: List<String> = emptyList(),
    val defaultModel: String? = null,
    val isEnabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    /** 该渠道显式允许明文 HTTP；默认只允许 HTTPS。开启后仅放行该渠道 Base URL 的主机。 */
    val allowCleartext: Boolean = false,
)
