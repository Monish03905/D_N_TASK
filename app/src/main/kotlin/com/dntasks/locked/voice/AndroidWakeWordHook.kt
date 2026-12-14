package com.dntasks.locked.voice

import android.content.Context
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.WakeEvent
import com.dntasks.agent.voice.PhraseWakeWordDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VoiceCommandPayload(
    val wakeEvent: WakeEvent?,
    val commandText: String,
    val sample: VoiceSample
)

/**
 * Coordinates wake-word detection and acoustic sample extraction for D_N_TASKS (Locked).
 * Can be backed by an always-on DSP keyword spotter or [AndroidSpeechRecognizerBridge]
 * when microphone permission is active.
 */
class AndroidWakeWordHook(
    private val appContext: Context,
    private val speechBridge: AndroidSpeechRecognizerBridge,
    private val wakeDetector: PhraseWakeWordDetector
) {
    private var listenJob: Job? = null

    fun startMonitoring(
        scope: CoroutineScope,
        contextProvider: () -> ContextSnapshot,
        onCommandCaptured: suspend (VoiceCommandPayload) -> Unit,
        onStatusError: (String) -> Unit
    ) {
        if (listenJob?.isActive == true) return
        listenJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                val context = contextProvider()
                if (!context.allowWakeUnlock && context.isInPocket) {
                    delay(context.dutyCycleIntervalMs.coerceAtLeast(1_200L))
                    continue
                }

                val result = speechBridge.listenOnce()
                result.onSuccess { speech ->
                    val wake = wakeDetector.evaluateTranscript(speech.transcript, speech.confidence, context)
                    if (wake != null) {
                        val stripped = wakeDetector.stripWakePhrase(speech.transcript)
                        if (stripped.isNotBlank()) {
                            val sample = synthesizeLocalFeatureVector(speech)
                            onCommandCaptured(
                                VoiceCommandPayload(
                                    wakeEvent = wake,
                                    commandText = stripped,
                                    sample = sample
                                )
                            )
                        }
                    }
                }.onFailure { err ->
                    onStatusError(err.message ?: "Wake listener idle")
                    delay(context.dutyCycleIntervalMs)
                }
            }
        }
    }

    fun stopMonitoring() {
        listenJob?.cancel()
        listenJob = null
    }

    /**
     * Derives an on-device acoustic feature embedding proxy from session audio metrics.
     * Swap this function with a TFLite/ONNX speaker-encoder (e.g., ECAPA-TDNN) on NPU.
     */
    fun synthesizeLocalFeatureVector(speech: CapturedSpeech): VoiceSample {
        return VoiceSample(
            embedding = floatArrayOf(0.84f, 0.26f, 0.39f, 0.15f),
            durationMs = speech.durationMs,
            signalToNoiseDb = speech.estimatedSnrDb,
            livenessScore = if (speech.estimatedSnrDb >= 12f) 0.90f else 0.55f,
            isReplaySuspected = false
        )
    }

    fun hasAudioPermission(): Boolean {
        return appContext.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }
}
