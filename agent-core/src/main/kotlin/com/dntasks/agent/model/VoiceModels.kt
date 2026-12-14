package com.dntasks.agent.model

data class WakeEvent(
    val wakePhrase: String,
    val confidence: Double,
    val triggeredWhileLocked: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class VoiceSample(
    val embedding: FloatArray,
    val durationMs: Long,
    val signalToNoiseDb: Float,
    val livenessScore: Float,
    val isReplaySuspected: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VoiceSample) return false
        return embedding.contentEquals(other.embedding) &&
            durationMs == other.durationMs &&
            signalToNoiseDb == other.signalToNoiseDb &&
            livenessScore == other.livenessScore &&
            isReplaySuspected == other.isReplaySuspected
    }

    override fun hashCode(): Int {
        var result = embedding.contentHashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + signalToNoiseDb.hashCode()
        result = 31 * result + livenessScore.hashCode()
        result = 31 * result + isReplaySuspected.hashCode()
        return result
    }
}

data class VoiceprintProfile(
    val ownerId: String,
    val displayName: String,
    val referenceEmbedding: FloatArray,
    val similarityThreshold: Float = 0.82f,
    val minLivenessScore: Float = 0.70f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VoiceprintProfile) return false
        return ownerId == other.ownerId &&
            displayName == other.displayName &&
            referenceEmbedding.contentEquals(other.referenceEmbedding) &&
            similarityThreshold == other.similarityThreshold &&
            minLivenessScore == other.minLivenessScore
    }

    override fun hashCode(): Int {
        var result = ownerId.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + referenceEmbedding.contentHashCode()
        result = 31 * result + similarityThreshold.hashCode()
        result = 31 * result + minLivenessScore.hashCode()
        return result
    }
}

enum class VoiceAuthStatus {
    VERIFIED,
    LOW_SIMILARITY,
    REPLAY_ATTACK_BLOCKED,
    POOR_AUDIO_QUALITY,
    NO_PROFILE_ENROLLED
}

data class VoiceAuthResult(
    val status: VoiceAuthStatus,
    val similarityScore: Float,
    val livenessScore: Float,
    val verificationLatencyMs: Long,
    val reason: String
) {
    val isAuthenticated: Boolean
        get() = status == VoiceAuthStatus.VERIFIED
}

enum class UnlockOutcome {
    ALREADY_UNLOCKED,
    UNLOCKED_BY_VOICE,
    FALLBACK_TO_DEVICE_CREDENTIAL,
    DENIED_SPOOF_OR_MISMATCH,
    BLOCKED_IN_POCKET
}

data class VoiceUnlockDecision(
    val outcome: UnlockOutcome,
    val authResult: VoiceAuthResult?,
    val message: String
)
