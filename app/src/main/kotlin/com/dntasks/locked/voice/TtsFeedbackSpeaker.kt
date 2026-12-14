package com.dntasks.locked.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.FeedbackMode
import java.util.Locale

/**
 * Context-aware speech feedback wrapper using Android [TextToSpeech].
 * Respects pocket suppression and adapts verbosity for hands-free driving vs stationary mode.
 */
class TtsFeedbackSpeaker(context: Context) {

    @Volatile
    private var ready = false

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
        }
    }

    init {
        tts.language = Locale.US
    }

    fun speak(message: String, contextSnapshot: ContextSnapshot) {
        if (!ready) return
        if (contextSnapshot.feedbackMode == FeedbackMode.SUPPRESSED_IN_POCKET) return
        if (!contextSnapshot.preferAudioConfirmation &&
            contextSnapshot.feedbackMode == FeedbackMode.VISUAL_AND_CHIME
        ) {
            return
        }
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "dntasks-tts")
    }

    fun speakMandatoryPrompt(prompt: String, contextSnapshot: ContextSnapshot) {
        if (!ready || contextSnapshot.feedbackMode == FeedbackMode.SUPPRESSED_IN_POCKET) return
        tts.speak(prompt, TextToSpeech.QUEUE_FLUSH, null, "dntasks-confirm")
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
