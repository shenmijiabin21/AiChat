package com.aichat.app.data.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.aichat.app.domain.voice.SttProvider
import com.aichat.app.domain.voice.SttResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * 基于系统 SpeechRecognizer 的语音转文字：
 * - 仅在用户主动点击麦克风时启动（由 UI 申请 RECORD_AUDIO 权限），不后台录音、不上传音频；
 * - 设备无识别服务或识别失败时返回 Unavailable/Failed，由 UI 回退到键盘输入；
 * - 结果取识别器返回的最佳候选文本，空结果视为未识别到。
 */
@Singleton
class SystemSttProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : SttProvider {

    private var recognizer: SpeechRecognizer? = null
    private var activeContinuation: ((SttResult) -> Unit)? = null

    override suspend fun listen(): SttResult {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return SttResult.Unavailable("设备上没有可用的语音识别服务")
        }
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val engine = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
                if (engine == null) {
                    cont.resume(SttResult.Unavailable("无法启动语音识别"))
                    return@suspendCancellableCoroutine
                }
                recognizer = engine
                var settled = false
                fun finish(result: SttResult) {
                    if (settled) return
                    settled = true
                    activeContinuation = null
                    runCatching { engine.destroy() }
                    if (recognizer === engine) recognizer = null
                    if (cont.isActive) cont.resume(result)
                }
                activeContinuation = ::finish
                engine.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                    override fun onError(error: Int) {
                        val message = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "没有识别到语音，请再试一次"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "等待语音超时"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少录音权限"
                            SpeechRecognizer.ERROR_NETWORK -> "语音识别需要网络，当前不可用"
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络超时"
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别正忙，请稍后再试"
                            SpeechRecognizer.ERROR_AUDIO -> "录音出错"
                            else -> "语音识别失败（$error）"
                        }
                        finish(SttResult.Failed(message))
                    }

                    override fun onResults(results: Bundle?) {
                        val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val best = texts.firstOrNull()?.trim().orEmpty()
                        if (best.isEmpty()) finish(SttResult.Failed("没有识别到语音，请再试一次"))
                        else finish(SttResult.Success(best))
                    }
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                runCatching { engine.startListening(intent) }.onFailure {
                    finish(SttResult.Failed("无法开始录音：${it.message ?: "未知错误"}"))
                }
                cont.invokeOnCancellation { finish(SttResult.Cancelled) }
            }
        }
    }

    override fun cancel() {
        activeContinuation?.invoke(SttResult.Cancelled)
        activeContinuation = null
        runCatching { recognizer?.cancel() }
    }

    override fun release() {
        cancel()
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
