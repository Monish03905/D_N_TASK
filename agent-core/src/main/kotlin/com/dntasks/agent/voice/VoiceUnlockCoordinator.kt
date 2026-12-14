package com.dntasks.agent.voice

import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.UnlockOutcome
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceUnlockDecision

/**
 * Coordinates pocket-state checks, speaker verification, and Android Keyguard dismissal
 * with deterministic fallback to OS credential unlock when direct dismissal is disallowed.
 */
class VoiceUnlockCoordinator(
    private val speakerVerifier: SpeakerVerifier,
    private val keyguardBridge: KeyguardUnlockBridge
) {
    fun unlockIfNeeded(
        sample: VoiceSample,
        context: ContextSnapshot
    ): VoiceUnlockDecision {
        if (context.isInPocket) {
            return VoiceUnlockDecision(
                outcome = UnlockOutcome.BLOCKED_IN_POCKET,
                authResult = null,
                message = "Unlock suppressed because proximity sensor indicates device is in pocket."
            )
        }

        if (!keyguardBridge.isDeviceLocked()) {
            return VoiceUnlockDecision(
                outcome = UnlockOutcome.ALREADY_UNLOCKED,
                authResult = null,
                message = "Device is already unlocked."
            )
        }

        val authResult = speakerVerifier.verify(sample)
        if (!authResult.isAuthenticated) {
            return VoiceUnlockDecision(
                outcome = UnlockOutcome.DENIED_SPOOF_OR_MISMATCH,
                authResult = authResult,
                message = authResult.reason
            )
        }

        val dismissed = keyguardBridge.dismissKeyguardWithTrust(authResult)
        if (dismissed) {
            return VoiceUnlockDecision(
                outcome = UnlockOutcome.UNLOCKED_BY_VOICE,
                authResult = authResult,
                message = "Voiceprint verified (${"%.2f".format(authResult.similarityScore)}); lock screen dismissed."
            )
        }

        keyguardBridge.requestCredentialFallback()
        return VoiceUnlockDecision(
            outcome = UnlockOutcome.FALLBACK_TO_DEVICE_CREDENTIAL,
            authResult = authResult,
            message = "Voiceprint verified, but Android Keyguard requires secure PIN/biometric confirmation."
        )
    }
}
