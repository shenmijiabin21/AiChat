package com.aichat.app.data.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.aichat.app.domain.voice.TtsProvider
import com.aichat.app.domain.voice.TtsResult
import com.aichat.app.domain.voice.VoiceProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 基于系统 TextToSpeech 的基础朗读实现：
 * - 惰性初始化引擎，设备没有可用 TTS 引擎/语言不支持时返回 Unavailable，由 UI 提示；
 * - 朗读前按角色 [VoiceProfile] 设置语言、音色与语速；
 * - 支持停止（新一次朗读会先打断上一段）；引擎的 shutdown 由应用级生命周期管理。
 * 不承诺系统语音一定接近真人，仅提供基础朗读能力。
 */
@Singleton
class SystemTtsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : TtsProvider {

    private var tts: TextToSpeech? = null
    private var ready = false
    private var initFailed: String? = null
    private var initDeferred: CompletableDeferred<Boolean>? = null

    /** utteranceId → 完成信号；用于停止时释放等待方（如果上层选择等待播完）。 */
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    override val isSpeaking: Boolean
        get() = tts?.let { engine -> runCatching { engine.isSpeaking }.getOrDefault(false) } ?: false

    private suspend fun ensureReady(): Boolean = withContext(Dispatchers.Main) {
        if (ready && tts != null) return@withContext true
        initFailed?.let { return@withContext false }
        initDeferred?.let { return@withContext it.await() }
        val deferred = CompletableDeferred<Boolean>()
        initDeferred = deferred
        val engine = runCatching {
            TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    ready = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            pending.remove(utteranceId)?.complete(Unit)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            pending.remove(utteranceId)?.complete(Unit)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            pending.remove(utteranceId)?.complete(Unit)
                        }
                    })
                    deferred.complete(true)
                } else {
                    initFailed = "设备未安装可用的语音合成引擎"
                    deferred.complete(false)
                }
            }
        }.getOrNull()
        if (engine == null) {
            initFailed = "无法初始化语音合成引擎"
            deferred.complete(false)
        } else {
            tts = engine
        }
        deferred.await()
    }

    override suspend fun speak(text: String, profile: VoiceProfile): TtsResult {
        if (text.isBlank()) return TtsResult.Failed("没有可朗读的内容")
        if (!ensureReady()) return TtsResult.Unavailable(initFailed ?: "语音合成不可用")
        val engine = tts ?: return TtsResult.Unavailable("语音合成不可用")
        return withContext(Dispatchers.Main) {
            val locale = profile.language?.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) }
                ?: Locale.getDefault()
            val langResult = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_MISSING_DATA)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                return@withContext TtsResult.Unavailable("系统缺少该语言（${locale.displayName}）的语音数据")
            }
            // 音色：按用户设置的 Voice 名称匹配，找不到则沿用系统默认音色。
            val voiceName = profile.voiceName?.takeIf { it.isNotBlank() }
            if (voiceName != null) {
                val voice = runCatching { engine.voices?.firstOrNull { it.name == voiceName } }.getOrNull()
                if (voice != null) {
                    runCatching { engine.voice = voice }
                    runCatching { engine.setLanguage(voice.locale) }
                }
            }
            runCatching { engine.setSpeechRate(profile.effectiveRate()) }
            val utteranceId = "aichat-${UUID.randomUUID()}"
            pending[utteranceId] = CompletableDeferred()
            val result = runCatching {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)
            if (result == TextToSpeech.ERROR) {
                pending.remove(utteranceId)?.complete(Unit)
                TtsResult.Failed("朗读启动失败")
            } else {
                TtsResult.Started
            }
        }
    }

    /** 当前可用的系统音色（用于设置页展示）；引擎未就绪时返回空列表。 */
    suspend fun availableVoices(): List<String> {
        if (!ensureReady()) return emptyList()
        return withContext(Dispatchers.Main) {
            runCatching { tts?.voices.orEmpty().map { it.name }.sorted() }.getOrDefault(emptyList())
        }
    }

    override fun stop() {
        runCatching { tts?.stop() }
        pending.values.forEach { it.complete(Unit) }
        pending.clear()
    }

    override fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
        initDeferred = null
        initFailed = null
    }
}
