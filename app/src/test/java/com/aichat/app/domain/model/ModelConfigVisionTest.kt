package com.aichat.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelConfigVisionTest {

    @Test
    fun `unknown config or unknown capability does not allow vision`() {
        assertEquals(VisionGate.UNKNOWN, ModelConfig.visionGate(null))
        assertEquals(VisionGate.UNKNOWN, ModelConfig.visionGate(ModelConfig("p", "m")))
        assertFalse(VisionGate.UNKNOWN.allowsVision())
    }

    @Test
    fun `explicit support is required to allow vision`() {
        assertEquals(VisionGate.SUPPORTED, ModelConfig.visionGate(ModelConfig("p", "m", supportsVision = true)))
        assertTrue(VisionGate.SUPPORTED.allowsVision())
        assertEquals(VisionGate.UNSUPPORTED, ModelConfig.visionGate(ModelConfig("p", "m", supportsVision = false)))
        assertFalse(VisionGate.UNSUPPORTED.allowsVision())
    }

    @Test
    fun `request budget respects context window output reservation and minimum`() {
        val config = ModelConfig("p", "m", contextWindow = 128_000, maxOutputTokens = 8192)
        assertEquals(128_000 - 8192 - ModelConfig.SAFETY_MARGIN, ModelConfig.requestBudget(config))
        // 未配置上下文窗口时使用保守值 8192 - 2048 - 512 = 5632。
        assertEquals(ModelConfig.CONSERVATIVE_CONTEXT_WINDOW - ModelConfig.CONSERVATIVE_MAX_OUTPUT - ModelConfig.SAFETY_MARGIN, ModelConfig.requestBudget(null))
        // 极小窗口时下限保护。
        val tiny = ModelConfig("p", "m", contextWindow = 100, maxOutputTokens = 100)
        assertEquals(ModelConfig.MIN_BUDGET, ModelConfig.requestBudget(tiny))
    }
}
