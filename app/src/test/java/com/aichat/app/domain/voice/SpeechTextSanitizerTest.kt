package com.aichat.app.domain.voice

import com.aichat.app.domain.model.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextSanitizerTest {

    @Test
    fun `removes markdown markers and code blocks`() {
        val markdown = "# 标题\n\n这是 **粗体** 和 `inline`。\n\n```kotlin\nval x = 1\n```\n\n- 列表项\n> 引用"
        val text = SpeechTextSanitizer.sanitize(markdown)
        assertFalse(text.contains("**"))
        assertFalse(text.contains("`"))
        assertFalse(text.contains("val x = 1"))
        assertTrue(text.contains("代码内容已省略"))
        assertTrue(text.contains("标题"))
        assertTrue(text.contains("列表项"))
        assertFalse(text.contains(">"))
    }

    @Test
    fun `keeps link text and collapses whitespace`() {
        val text = SpeechTextSanitizer.sanitize("看 [这里](https://example.com)   和\n\n![图片](a.png)")
        assertEquals("看 这里 和 图片", text)
    }

    @Test
    fun `blank input yields empty and long input is truncated`() {
        assertEquals("", SpeechTextSanitizer.sanitize("   "))
        val long = "啊".repeat(5000)
        assertEquals(4000, SpeechTextSanitizer.sanitize(long).length)
    }

    @Test
    fun `voice profile from friend clamps rate and carries autoRead`() {
        val friend = Friend(
            id = "f1", name = "小艾", avatar = "🙂", signature = "", status = "online",
            systemPrompt = "人设", greeting = "", createdAt = 0, updatedAt = 0,
            ttsLanguage = "zh-CN", ttsVoice = "voice-a", ttsRate = 3.5f, autoRead = true,
        )
        val profile = VoiceProfile.fromFriend(friend)
        assertEquals("zh-CN", profile.language)
        assertEquals("voice-a", profile.voiceName)
        assertEquals(2.0f, profile.effectiveRate())
        assertTrue(profile.autoRead)
        assertEquals(1.0f, VoiceProfile().effectiveRate())
    }
}
