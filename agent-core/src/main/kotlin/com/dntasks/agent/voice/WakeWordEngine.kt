package com.dntasks.agent.voice

import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.WakeEvent

interface WakeWordEngine {
    fun evaluateTranscript(
        transcript: String,
        confidence: Double,
        context: ContextSnapshot
    ): WakeEvent?

    fun stripWakePhrase(transcript: String): String
}

/**
 * Lightweight phrase-based wake hook supporting configurable wake phrases and
 * pocket-guard suppression via [ContextSnapshot].
 */
class PhraseWakeWordDetector(
    private val wakePhrases: List<String> = listOf(
        "hey locked",
        "ok locked",
        "okay locked",
        "locked"
    ),
    private val minConfidence: Double = 0.65
) : WakeWordEngine {

    override fun evaluateTranscript(
        transcript: String,
        confidence: Double,
        context: ContextSnapshot
    ): WakeEvent? {
        if (!context.allowWakeUnlock && context.isInPocket) return null
        if (confidence < minConfidence) return null

        val normalized = transcript.trim().lowercase()
        val matched = wakePhrases.firstOrNull { phrase ->
            normalized == phrase ||
                normalized.startsWith("$phrase ") ||
                normalized.startsWith("$phrase,") ||
                normalized.contains(" $phrase ")
        } ?: return null

        return WakeEvent(
            wakePhrase = matched,
            confidence = confidence,
            triggeredWhileLocked = context.isDeviceLocked
        )
    }

    override fun stripWakePhrase(transcript: String): String {
        var cleaned = transcript.trim()
        val lower = cleaned.lowercase()
        for (phrase in wakePhrases.sortedByDescending { it.length }) {
            if (lower.startsWith(phrase)) {
                cleaned = cleaned.substring(phrase.length).trimStart(' ', ',', ':', ';', '-')
                break
            }
        }
        return cleaned
    }
}
