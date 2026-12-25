package com.aichat.app.data.repository

import com.aichat.app.data.datastore.ApiKeyStore
import com.aichat.app.data.local.ModelConfigDao
import com.aichat.app.data.local.ModelConfigEntity
import com.aichat.app.data.local.ProviderDao
import com.aichat.app.data.local.ProviderEntity
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.remote.ProviderRuntime
import com.aichat.app.data.remote.RemoteResult
import com.aichat.app.domain.model.ModelConfig
import com.aichat.app.domain.model.ProviderConfig
import com.aichat.app.domain.model.ProviderTestResult
import com.aichat.app.domain.model.ProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProviderRepository @Inject constructor(
    private val dao: ProviderDao,
    private val apiKeyStore: ApiKeyStore,
    private val llmGateway: LlmGateway,
    private val modelConfigDao: ModelConfigDao,
) {
    val providers: Flow<List<ProviderConfig>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun get(id: String): ProviderConfig? = dao.findById(id)?.toDomain()

    suspend fun findFirstEnabled(): ProviderConfig? = dao.findFirstEnabled()?.toDomain()

    suspend fun apiKey(id: String): String? = apiKeyStore.load(id)

    suspend fun hasApiKey(id: String): Boolean = apiKeyStore.has(id)

    suspend fun save(
        id: String?,
        type: ProviderType,
        name: String,
        baseUrl: String,
        apiKey: String?,
        modelIds: List<String>,
        defaultModel: String?,
        allowCleartext: Boolean = false,
    ): ProviderConfig {
        val existing = id?.let { dao.findById(it) }
        val now = System.currentTimeMillis()
        val entity = ProviderEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            type = type.name,
            name = name.trim(),
            baseUrl = baseUrl.trim(),
            modelIds = modelIds.distinct().filter { it.isNotBlank() },
            defaultModel = defaultModel?.takeIf { it.isNotBlank() } ?: modelIds.firstOrNull(),
            isEnabled = existing?.isEnabled ?: true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            allowCleartext = allowCleartext,
        )
        dao.upsert(entity)
        // apiKey 为 null 表示沿用已保存的 Key；空字符串表示显式清空。
        if (apiKey != null) apiKeyStore.save(entity.id, apiKey)
        return entity.toDomain()
    }

    suspend fun delete(id: String) {
        dao.delete(id)
        apiKeyStore.delete(id)
        modelConfigDao.deleteByProvider(id)
    }

    suspend fun testConnection(
        type: ProviderType,
        baseUrl: String,
        apiKey: String?,
        existingId: String?,
        allowCleartext: Boolean = false,
    ): ProviderTestResult {
        val key = apiKey?.takeIf { it.isNotBlank() }
            ?: existingId?.let { apiKeyStore.load(it) }
        if (key.isNullOrBlank()) return ProviderTestResult.Failure("请先填写 API Key")
        if (baseUrl.isBlank()) return ProviderTestResult.Failure("请先填写 Base URL")
        val runtime = ProviderRuntime(type, baseUrl, key, allowCleartext = allowCleartext)
        return when (val r = llmGateway.testConnection(runtime)) {
            is RemoteResult.Success -> ProviderTestResult.Success(r.value)
            is RemoteResult.Failure -> ProviderTestResult.Failure(formatError(r))
        }
    }

    suspend fun fetchModels(providerId: String): RemoteResult<List<String>> {
        val config = dao.findById(providerId) ?: return RemoteResult.Failure(null, "渠道不存在")
        val key = apiKeyStore.load(providerId) ?: return RemoteResult.Failure(401, "缺少 API Key")
        val runtime = ProviderRuntime(config.type(), config.baseUrl, key, allowCleartext = config.allowCleartext)
        return runCatching {
            llmGateway.listModels(runtime)
        }.getOrElse { RemoteResult.Failure(null, it.message ?: "拉取失败") }
    }

    // ---- 模型能力配置 ----

    suspend fun modelConfig(providerId: String, modelId: String): ModelConfig? =
        modelConfigDao.find(providerId, modelId)?.toDomain()

    suspend fun modelConfigs(providerId: String): List<ModelConfig> =
        modelConfigDao.listByProvider(providerId).map { it.toDomain() }

    suspend fun saveModelConfig(config: ModelConfig) {
        modelConfigDao.upsert(
            ModelConfigEntity(
                providerId = config.providerId,
                modelId = config.modelId,
                contextWindow = config.contextWindow?.takeIf { it > 0 },
                maxOutputTokens = config.maxOutputTokens?.takeIf { it > 0 },
                supportsVision = config.supportsVision,
                supportsReasoning = config.supportsReasoning,
                supportsTools = config.supportsTools,
                supportsStreaming = config.supportsStreaming,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteModelConfig(providerId: String, modelId: String) =
        modelConfigDao.delete(providerId, modelId)

    private fun formatError(r: RemoteResult.Failure): String =
        if (r.code != null) "HTTP ${r.code}：${r.message}" else r.message

    private fun ProviderEntity.toDomain() = ProviderConfig(
        id = id,
        type = type(),
        name = name,
        baseUrl = baseUrl,
        modelIds = modelIds,
        defaultModel = defaultModel,
        isEnabled = isEnabled,
        allowCleartext = allowCleartext,
    )

    private fun ModelConfigEntity.toDomain() = ModelConfig(
        providerId = providerId,
        modelId = modelId,
        contextWindow = contextWindow,
        maxOutputTokens = maxOutputTokens,
        supportsVision = supportsVision,
        supportsReasoning = supportsReasoning,
        supportsTools = supportsTools,
        supportsStreaming = supportsStreaming,
        updatedAt = updatedAt,
    )

    private fun ProviderEntity.type(): ProviderType =
        runCatching { ProviderType.valueOf(type) }.getOrDefault(ProviderType.OPENAI_COMPAT)
}
