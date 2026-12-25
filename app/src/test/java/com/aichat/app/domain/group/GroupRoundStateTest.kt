package com.aichat.app.domain.group

import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupRoundStateTest {

    private fun friend(id: String, name: String) = Friend(
        id = id, name = name, avatar = "🙂", signature = "", status = "online",
        systemPrompt = "人设", greeting = "", createdAt = 0, updatedAt = 0,
    )

    private val members = listOf(
        friend("f1", "小艾"),
        friend("f2", "翻译官"),
        friend("f3", "代码导师"),
    )

    @Test
    fun `plan round with valid mention selects only mentioned`() {
        val plan = GroupReplyOrchestrator.planRound("@翻译官 翻译一下", members)
        assertEquals(listOf("翻译官"), plan.responders.map { it.name })
        assertEquals(0, plan.truncatedCount)
        assertFalse(plan.invalidMention)
    }

    @Test
    fun `plan round with invalid mention does not trigger everyone`() {
        val plan = GroupReplyOrchestrator.planRound("@路人甲 在吗", members)
        assertTrue(plan.responders.isEmpty())
        assertTrue(plan.invalidMention)
    }

    @Test
    fun `plan round without mention falls back to everyone`() {
        val plan = GroupReplyOrchestrator.planRound("大家好", members)
        assertEquals(3, plan.responders.size)
        assertFalse(plan.invalidMention)
    }

    @Test
    fun `plan round caps responders and reports truncated count`() {
        val plan = GroupReplyOrchestrator.planRound("都说两句", members, maxReplyPerRound = 2)
        assertEquals(listOf("小艾", "翻译官"), plan.responders.map { it.name })
        assertEquals(1, plan.truncatedCount)
    }

    @Test
    fun `duplicate member names both bind by stable id`() {
        val sameName = listOf(friend("a", "小艾"), friend("b", "小艾"), friend("c", "翻译官"))
        val plan = GroupReplyOrchestrator.planRound("@小艾 你好", sameName)
        assertEquals(listOf("a", "b"), plan.responders.map { it.id })
        assertFalse(plan.invalidMention)
    }

    @Test
    fun `round tracker records lifecycle and usage`() {
        var round = GroupRoundTracker.start("round-1", "u1", listOf("f1", "f2"))
        assertEquals(2, round.pendingCount)
        round = GroupRoundTracker.markStreaming(round, "f1", "m1", "model-a")
        assertEquals(1, round.streamingCount)
        round = GroupRoundTracker.markCompleted(round, "f1", "m1", "model-a", 100, 40)
        assertEquals(1, round.completedCount)
        assertEquals(100, round.totalPromptTokens)
        assertEquals(40, round.totalCompletionTokens)
        assertTrue(round.hasAnyUsage)
        round = GroupRoundTracker.markFailed(round, "f2", "网络超时", "m2")
        assertEquals(1, round.failedCount)
        assertTrue(GroupRoundTracker.canRetry(round, "f2"))
        assertFalse(GroupRoundTracker.canRetry(round, "f1"))
    }

    @Test
    fun `failed or skipped member can be retried individually`() {
        var round = GroupRoundTracker.start("r", "u1", listOf("f1", "f2"))
        round = GroupRoundTracker.markFailed(round, "f2", "失败")
        round = GroupRoundTracker.prepareRetry(round, "f2", "req-2")
        val member = round.members.first { it.friendId == "f2" }
        assertEquals(GroupMemberReplyStatus.PENDING, member.status)
        assertEquals("req-2", member.requestId)
        assertEquals(2, round.pendingCount) // f1 仍待回答 + f2 重置为待回答

        round = GroupRoundTracker.markSkipped(round, "f2")
        assertEquals(1, round.skippedCount)
        assertTrue(GroupRoundTracker.canRetry(round, "f2"))
    }

    @Test
    fun `retry is ignored for members that are not failed or skipped`() {
        var round = GroupRoundTracker.start("r", "u1", listOf("f1"))
        round = GroupRoundTracker.markCompleted(round, "f1", "m1", "model", 10, 5)
        round = GroupRoundTracker.prepareRetry(round, "f1", "req-x")
        val member = round.members.single()
        assertEquals(GroupMemberReplyStatus.COMPLETED, member.status)
        assertEquals(1, round.completedCount)
    }

    @Test
    fun `usage is unknown when no member reported tokens`() {
        val round = GroupRoundTracker.start("r", "u1", listOf("f1", "f2"))
        assertFalse(round.hasAnyUsage)
        assertEquals(0, round.totalPromptTokens)
    }
}
