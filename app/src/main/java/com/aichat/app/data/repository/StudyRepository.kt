package com.aichat.app.data.repository

import com.aichat.app.data.local.StudyAttemptEntity
import com.aichat.app.data.local.StudyDao
import com.aichat.app.data.local.StudyTopicEntity
import com.aichat.app.domain.model.StudyAttempt
import com.aichat.app.domain.model.StudyTopic
import com.aichat.app.domain.model.TutorConfig
import com.aichat.app.domain.role.RoleConfigCodec
import com.aichat.app.domain.role.StudyOverview
import com.aichat.app.domain.role.StudyStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 辅导老师数据（v0.6.0 / P4）：
 * - 学习主题与答题尝试按好友隔离；每次尝试原样记录（不把错误答案覆盖为正确）；
 * - 本地规则统计练习次数与正确率，不生成能力等级或考试分数；
 * - 老师教学参数保存在 friend_capabilities 的 configJson（study.explain 项），不属于私密记录。
 */
@Singleton
class StudyRepository @Inject constructor(
    private val studyDao: StudyDao,
    private val capabilityRepository: RoleCapabilityRepository,
) {
    fun observeTopics(friendId: String): Flow<List<StudyTopic>> =
        studyDao.observeTopics(friendId).map { list -> list.map { it.toDomain() } }

    fun observeAttempts(friendId: String): Flow<List<StudyAttempt>> =
        studyDao.observeAttempts(friendId).map { list -> list.map { it.toDomain() } }

    suspend fun listTopics(friendId: String): List<StudyTopic> = studyDao.listTopics(friendId).map { it.toDomain() }

    suspend fun listAttempts(friendId: String): List<StudyAttempt> = studyDao.listAttempts(friendId).map { it.toDomain() }

    suspend fun overview(friendId: String): StudyOverview = StudyStats.overview(listAttempts(friendId))

    /** 找到或创建主题（按好友 + 标题），返回 topicId。 */
    suspend fun ensureTopic(friendId: String, title: String, subject: String = "", now: Long = System.currentTimeMillis()): String {
        val clean = title.trim().take(100).ifEmpty { "未分类" }
        studyDao.findTopicByTitle(friendId, clean)?.let { return it.id }
        val entity = StudyTopicEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            subject = subject.trim().take(60),
            title = clean,
            createdAt = now,
            updatedAt = now,
        )
        studyDao.upsertTopic(entity)
        return entity.id
    }

    /**
     * 记录一次答题尝试；topicTitle 非空时自动关联/创建主题。
     * correct 为 null 表示尚未判定（如简答题待评估），不影响正确率分母。
     */
    suspend fun recordAttempt(
        friendId: String,
        topicTitle: String,
        questionType: String,
        question: String,
        userAnswer: String,
        correct: Boolean?,
        correctAnswer: String = "",
        explanation: String = "",
        evaluationSource: String = "LOCAL",
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis(),
    ): StudyAttempt {
        val topicId = topicTitle.trim().takeIf { it.isNotEmpty() }?.let { ensureTopic(friendId, it, now = now) }
        val entity = StudyAttemptEntity(
            id = UUID.randomUUID().toString(),
            ownerFriendId = friendId,
            topicId = topicId,
            topicTitle = topicTitle.trim().take(100),
            questionType = questionType,
            question = question.trim().take(1000),
            userAnswer = userAnswer.trim().take(2000),
            correct = correct,
            correctAnswer = correctAnswer.trim().take(1000),
            explanation = explanation.trim().take(1000),
            evaluationSource = evaluationSource,
            createdAt = now,
            sourceMessageId = sourceMessageId,
        )
        studyDao.upsertAttempt(entity)
        return entity.toDomain()
    }

    /** 简答题评估（AI 或用户手动修正）：标注来源，不覆盖原始作答。 */
    suspend fun evaluateAttempt(id: String, correct: Boolean?, answer: String? = null, source: String, explanation: String? = null) {
        val existing = studyDao.listAllAttempts().firstOrNull { it.id == id } ?: return
        studyDao.updateAttemptResult(
            id = id,
            correct = correct,
            answer = answer?.trim()?.take(2000) ?: existing.userAnswer,
            source = source,
            explanation = explanation?.trim()?.take(1000) ?: existing.explanation,
        )
    }

    suspend fun deleteTopic(topicId: String) {
        studyDao.deleteAttemptsByTopic(topicId)
        studyDao.deleteTopic(topicId)
    }

    suspend fun deleteAttempt(id: String) = studyDao.deleteAttempt(id)

    suspend fun deleteAll(friendId: String) {
        studyDao.deleteAttemptsByFriend(friendId)
        studyDao.deleteTopicsByFriend(friendId)
    }

    /** 老师配置（科目/难度/讲解方式/题量）保存在 study.explain 的 configJson。 */
    suspend fun tutorConfig(friendId: String): TutorConfig =
        RoleConfigCodec.decodeTutor(capabilityRepository.configJson(friendId, com.aichat.app.domain.role.CapabilityIds.STUDY_EXPLAIN))
            ?: TutorConfig()

    suspend fun saveTutorConfig(friendId: String, config: TutorConfig) {
        capabilityRepository.saveConfig(
            friendId,
            com.aichat.app.domain.role.CapabilityIds.STUDY_EXPLAIN,
            RoleConfigCodec.encodeTutor(TutorConfig.normalize(config)),
        )
    }

    private fun StudyTopicEntity.toDomain() = StudyTopic(
        id = id, ownerFriendId = ownerFriendId, subject = subject, title = title,
        createdAt = createdAt, updatedAt = updatedAt,
    )

    private fun StudyAttemptEntity.toDomain() = StudyAttempt(
        id = id, ownerFriendId = ownerFriendId, topicId = topicId, topicTitle = topicTitle,
        questionType = questionType, question = question, userAnswer = userAnswer,
        correct = correct, correctAnswer = correctAnswer, explanation = explanation,
        evaluationSource = evaluationSource, createdAt = createdAt, sourceMessageId = sourceMessageId,
    )
}
