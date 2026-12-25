package com.aichat.app.domain.role

import com.aichat.app.domain.model.StudyAttempt

/** 一个主题的练习统计（透明规则，不产生能力等级/考试分数）。 */
data class TopicStat(
    val topicTitle: String,
    val attempts: Int,
    val judged: Int,
    val correct: Int,
    /** 已判定的尝试中正确率（0f–1f）；没有判定结果时为 null。 */
    val accuracy: Float?,
    /** 最近一次答错的时间（用于复习建议）；没有错题时为 null。 */
    val lastWrongAt: Long?,
    /** 复习建议：先看最近错过的主题。 */
    val needsReview: Boolean,
)

data class StudyOverview(
    val totalAttempts: Int,
    val judgedAttempts: Int,
    val correctAttempts: Int,
    val accuracy: Float?,
    val topics: List<TopicStat>,
    /** 薄弱点：错题较多或正确率偏低的主题标题（简单透明规则）。 */
    val weakTopics: List<String>,
)

/**
 * 学习统计（纯规则）：
 * - 只按本地记录的答题尝试计算次数与正确率；
 * - 不生成「能力等级/标准化考试分数」等无依据结论；
 * - 未判定（如简答题尚未评估）的尝试计入次数但不计入正确率分母。
 */
object StudyStats {

    const val WEAK_MIN_WRONG = 2
    const val WEAK_MAX_ACCURACY = 0.6f

    fun overview(attempts: List<StudyAttempt>): StudyOverview {
        val judged = attempts.filter { it.correct != null }
        val correct = judged.count { it.correct == true }
        val byTopic = attempts
            .filter { it.topicTitle.isNotBlank() }
            .groupBy { it.topicTitle.trim() }
        val topics = byTopic.map { (title, list) ->
            val judgedList = list.filter { it.correct != null }
            val ok = judgedList.count { it.correct == true }
            val wrong = judgedList.size - ok
            val accuracy = if (judgedList.isEmpty()) null else ok.toFloat() / judgedList.size
            TopicStat(
                topicTitle = title,
                attempts = list.size,
                judged = judgedList.size,
                correct = ok,
                accuracy = accuracy,
                lastWrongAt = list.filter { it.correct == false }.maxOfOrNull { it.createdAt },
                needsReview = wrong > 0 && (wrong >= WEAK_MIN_WRONG || (accuracy ?: 1f) <= WEAK_MAX_ACCURACY),
            )
        }.sortedWith(compareByDescending<TopicStat> { it.needsReview }.thenBy { it.accuracy ?: 1f }.thenByDescending { it.attempts })

        return StudyOverview(
            totalAttempts = attempts.size,
            judgedAttempts = judged.size,
            correctAttempts = correct,
            accuracy = if (judged.isEmpty()) null else correct.toFloat() / judged.size,
            topics = topics,
            weakTopics = topics.filter { it.needsReview }.map { it.topicTitle },
        )
    }
}
