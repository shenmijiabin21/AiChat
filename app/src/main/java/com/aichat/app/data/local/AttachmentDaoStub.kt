package com.aichat.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** 默认占位实现：仅用于不关心附件的测试构造，生产由 Hilt 注入真实 DAO。 */
object AttachmentDaoStub : AttachmentDao {
    override fun observeAll(): Flow<List<AttachmentEntity>> = emptyFlow()
    override suspend fun listByMessage(messageId: String): List<AttachmentEntity> = emptyList()
    override suspend fun listByMessages(messageIds: List<String>): List<AttachmentEntity> = emptyList()
    override suspend fun findById(id: String): AttachmentEntity? = null
    override suspend fun listAll(): List<AttachmentEntity> = emptyList()
    override suspend fun upsertAll(items: List<AttachmentEntity>) {}
    override suspend fun deleteByMessage(messageId: String) {}
    override suspend fun pathsByThread(threadId: String): List<String> = emptyList()
    override suspend fun deleteByThread(threadId: String) {}
    override suspend fun delete(id: String) {}
}
