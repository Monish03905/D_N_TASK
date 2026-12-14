package com.dntasks.agent

import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.FeedbackMode
import com.dntasks.agent.model.MotionState
import com.dntasks.agent.model.UnlockOutcome
import com.dntasks.agent.model.VoiceAuthStatus
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.simulation.SimulatedDeviceExecutor
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.PhraseWakeWordDetector
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VoiceUnlockCoordinatorTest {

    private val ownerEmbedding = floatArrayOf(0.9f, 0.2f, 0.3f, 0.1f)
    private val unlockedContext = ContextSnapshot(
        motionState = MotionState.STATIONARY,
        isInPocket = false,
        isScreenOn = true,
        isDeviceLocked = true,
        feedbackMode = FeedbackMode.VISUAL_AND_CHIME,
        preferAudioConfirmation = false,
        allowWakeUnlock = true,
        summary = "stationary"
    )

    private fun createVerifier(): AcousticVoiceprintVerifier =
        AcousticVoiceprintVerifier().apply {
            enroll(VoiceprintProfile("monish", "Monish", ownerEmbedding))
        }

    @Test
    fun `unlocks device when owner voiceprint matches and liveness passes`() {
        val sim = SimulatedDeviceExecutor(initialLocked = true)
        val coordinator = VoiceUnlockCoordinator(createVerifier(), sim)
        val sample = VoiceSample(
            embedding = floatArrayOf(0.89f, 0.21f, 0.30f, 0.11f),
            durationMs = 950L,
            signalToNoiseDb = 22.0f,
            livenessScore = 0.91f
        )

        val decision = coordinator.unlockIfNeeded(sample, unlockedContext)
        assertEquals(UnlockOutcome.UNLOCKED_BY_VOICE, decision.outcome)
        assertFalse(sim.isLocked)
        assertTrue(decision.authResult?.isAuthenticated == true)
    }

    @Test
    fun `blocks replay attack even if acoustic embedding matches owner`() {
        val sim = SimulatedDeviceExecutor(initialLocked = true)
        val coordinator = VoiceUnlockCoordinator(createVerifier(), sim)
        val replay = VoiceSample(
            embedding = ownerEmbedding,
            durationMs = 1000L,
            signalToNoiseDb = 25.0f,
            livenessScore = 0.30f,
            isReplaySuspected = true
        )

        val decision = coordinator.unlockIfNeeded(replay, unlockedContext)
        assertEquals(UnlockOutcome.DENIED_SPOOF_OR_MISMATCH, decision.outcome)
        assertEquals(VoiceAuthStatus.REPLAY_ATTACK_BLOCKED, decision.authResult?.status)
        assertTrue(sim.isLocked)
    }

    @Test
    fun `falls back to device credential if keyguard policy blocks trust dismiss`() {
        val sim = SimulatedDeviceExecutor(initialLocked = true, allowKeyguardTrustUnlock = false)
        val coordinator = VoiceUnlockCoordinator(createVerifier(), sim)
        val sample = VoiceSample(ownerEmbedding, 900L, 20.0f, 0.9f)

        val decision = coordinator.unlockIfNeeded(sample, unlockedContext)
        assertEquals(UnlockOutcome.FALLBACK_TO_DEVICE_CREDENTIAL, decision.outcome)
        assertTrue(sim.credentialFallbackTriggered)
    }

    @Test
    fun `suppresses wake word and unlock while phone is in pocket`() {
        val sim = SimulatedDeviceExecutor(initialLocked = true)
        val coordinator = VoiceUnlockCoordinator(createVerifier(), sim)
        val pocketContext = unlockedContext.copy(
            isInPocket = true,
            isScreenOn = false,
            feedbackMode = FeedbackMode.SUPPRESSED_IN_POCKET,
            allowWakeUnlock = false
        )
        val wakeDetector = PhraseWakeWordDetector()

        assertNull(wakeDetector.evaluateTranscript("Hey Locked unlock phone", 0.95, pocketContext))
        val decision = coordinator.unlockIfNeeded(VoiceSample(ownerEmbedding, 900L, 20.0f, 0.9f), pocketContext)
        assertEquals(UnlockOutcome.BLOCKED_IN_POCKET, decision.outcome)

        val validWake = wakeDetector.evaluateTranscript("Hey Locked, open Play Store", 0.92, unlockedContext)
        assertNotNull(validWake)
        assertEquals("open Play Store", wakeDetector.stripWakePhrase("Hey Locked, open Play Store"))
    }
}
