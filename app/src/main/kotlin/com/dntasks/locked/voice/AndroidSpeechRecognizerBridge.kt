package com.dntasks.locked.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

data class CapturedSpeech(
    val transcript: String,
    val confidence: Double,
    val estimatedSnrDb: Float,
    val durationMs: Long
)

/**
 * Single-utterance Android [SpeechRecognizer] wrapper running on the main looper,
 * measuring speech duration and RMS-derived SNR for downstream voice verification.
 */
class AndroidSpeechRecognizerBridge(
    private val appContext: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    suspend fun listenOnce(languageTag: String = Locale.getDefault().toLanguageTag()): Result<CapturedSpeech> =
        suspendCancellableCoroutine { cont ->
            if (!isAvailable()) {
                cont.resume(Result.failure(IllegalStateException("SpeechRecognizer unavailable on device.")))
                return@suspendCancellableCoroutine
            }

            mainHandler.post {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                val startedAt = System.currentTimeMillis()
                var peakRms = 1.0f

                val listener = object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) {
                        if (rmsdB > peakRms) peakRms = rmsdB
                    }
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onError(error: Int) {
                        recognizer.destroy()
                        if (cont.isActive) {
                            cont.resume(Result.failure(IllegalStateException("Speech error code: $error")))
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                        val transcript = texts?.firstOrNull().orEmpty()
                        val confidence = scores?.firstOrNull()?.toDouble()?.coerceIn(0.0, 1.0) ?: 0.85
                        val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(350L)
                        recognizer.destroy()
                        if (cont.isActive) {
                            if (transcript.isBlank()) {
                                cont.resume(Result.failure(IllegalStateException("Empty speech transcript.")))
                            } else {
                                cont.resume(
                                    Result.success(
                                        CapturedSpeech(
                                            transcript = transcript,
                                            confidence = confidence,
                                            estimatedSnrDb = (peakRms + 12f).coerceIn(8f, 32f),
                                            durationMs = duration
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                recognizer.setRecognitionListener(listener)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)

                cont.invokeOnCancellation {
                    mainHandler.post {
                        recognizer.cancel()
                        recognizer.destroy()
                    }
                }
            }
        }
}
