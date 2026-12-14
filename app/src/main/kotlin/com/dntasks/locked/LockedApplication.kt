package com.dntasks.locked

import android.app.Application
import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.planner.ActionPlanner
import com.dntasks.agent.planner.SafetyGuardrails
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.PhraseWakeWordDetector

class LockedApplication : Application() {

    val voiceVerifier: AcousticVoiceprintVerifier by lazy {
        AcousticVoiceprintVerifier().apply {
            // Default owner reference vector; re-enrolled when user runs voice enrollment in app.
            enroll(
                VoiceprintProfile(
                    ownerId = "owner-primary",
                    displayName = "Monish",
                    referenceEmbedding = floatArrayOf(0.85f, 0.25f, 0.40f, 0.15f)
                )
            )
        }
    }

    val wakeWordDetector: PhraseWakeWordDetector by lazy { PhraseWakeWordDetector() }
    val contextMonitor: AdaptiveContextMonitor by lazy { AdaptiveContextMonitor() }
    val actionPlanner: ActionPlanner by lazy { ActionPlanner() }
    val safetyGuardrails: SafetyGuardrails by lazy { SafetyGuardrails() }
}
