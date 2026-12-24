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
)
