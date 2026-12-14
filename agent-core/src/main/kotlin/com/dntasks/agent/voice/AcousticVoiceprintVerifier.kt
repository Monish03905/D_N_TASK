package com.dntasks.agent.voice

import com.dntasks.agent.model.VoiceAuthResult
import com.dntasks.agent.model.VoiceAuthStatus
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile
import kotlin.math.sqrt

/**
 * On-device acoustic speaker verifier using L2 cosine similarity over speaker embeddings,
 * paired with SNR and anti-spoofing replay checks to reject recorded audio attacks.
 */
class AcousticVoiceprintVerifier(
    private val minSignalToNoiseDb: Float = 10.0f,
    private val minDurationMs: Long = 350L
) : SpeakerVerifier {

    private var enrolledProfile: VoiceprintProfile? = null

    override fun enroll(profile: VoiceprintProfile) {
        require(profile.referenceEmbedding.isNotEmpty()) {
            "Reference voiceprint embedding cannot be empty."
        }
        enrolledProfile = profile
    }

    override fun hasEnrolledProfile(): Boolean = enrolledProfile != null

    override fun clearProfile() {
        enrolledProfile = null
    }

    override fun verify(sample: VoiceSample): VoiceAuthResult {
        val startNs = System.nanoTime()
        val profile = enrolledProfile ?: return VoiceAuthResult(
            status = VoiceAuthStatus.NO_PROFILE_ENROLLED,
            similarityScore = 0f,
            livenessScore = sample.livenessScore,
            verificationLatencyMs = elapsedMs(startNs),
            reason = "No owner voiceprint profile enrolled."
        )

        if (sample.durationMs < minDurationMs || sample.signalToNoiseDb < minSignalToNoiseDb) {
            return VoiceAuthResult(
                status = VoiceAuthStatus.POOR_AUDIO_QUALITY,
                similarityScore = 0f,
                livenessScore = sample.livenessScore,
                verificationLatencyMs = elapsedMs(startNs),
                reason = "Voice sample rejected due to short duration or noisy background (SNR=${sample.signalToNoiseDb} dB)."
            )
        }

        if (sample.isReplaySuspected || sample.livenessScore < profile.minLivenessScore) {
            return VoiceAuthResult(
                status = VoiceAuthStatus.REPLAY_ATTACK_BLOCKED,
                similarityScore = 0f,
                livenessScore = sample.livenessScore,
                verificationLatencyMs = elapsedMs(startNs),
                reason = "Anti-spoofing check failed (liveness=${sample.livenessScore}, replaySuspected=${sample.isReplaySuspected})."
            )
        }

        val similarity = cosineSimilarity(profile.referenceEmbedding, sample.embedding)
        val latency = elapsedMs(startNs)
        return if (similarity >= profile.similarityThreshold) {
            VoiceAuthResult(
                status = VoiceAuthStatus.VERIFIED,
                similarityScore = similarity,
                livenessScore = sample.livenessScore,
                verificationLatencyMs = latency,
                reason = "Speaker verified as ${profile.displayName} (similarity=${"%.3f".format(similarity)})."
            )
        } else {
            VoiceAuthResult(
                status = VoiceAuthStatus.LOW_SIMILARITY,
                similarityScore = similarity,
                livenessScore = sample.livenessScore,
                verificationLatencyMs = latency,
                reason = "Voiceprint mismatch (similarity=${"%.3f".format(similarity)} < ${profile.similarityThreshold})."
            )
        }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom <= 1e-9) return 0f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
}
