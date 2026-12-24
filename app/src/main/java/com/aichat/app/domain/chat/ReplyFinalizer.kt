package com.aichat.app.domain.chat

/** 模型流式回复的最终状态。 */
sealed interface ReplyOutcome {
    data class Complete(val content: String, val reasoning: String?) : ReplyOutcome
    data class Stopped(val content: String, val reasoning: String?) : ReplyOutcome
    data class Failed(val content: String, val reasoning: String?, val message: String) : ReplyOutcome
}

/**
 * 收尾判定：把「正常结束 / 用户停止（协程被取消）/ 异常中断」三种情况统一成一个结果，
 * 调用方据此落库，避免出现消息永远停在 STREAMING 或两处并发写库。
 */
object ReplyFinalizer {
    fun decide(
        wasCancelled: Boolean,
        failure: String?,
        content: String,
        reasoning: String?,
    ): ReplyOutcome = when {
        wasCancelled -> ReplyOutcome.Stopped(content, reasoning)
        failure != null -> ReplyOutcome.Failed(content, reasoning, failure)
        else -> ReplyOutcome.Complete(content, reasoning)
    }
}
