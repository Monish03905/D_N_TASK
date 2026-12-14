package com.dntasks.agent.simulation

import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.executor.AgentExecutionLoop
import com.dntasks.agent.executor.ConfirmationHandler
import com.dntasks.agent.executor.ExecutionObserver
import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.SensorTelemetry
import com.dntasks.agent.model.StepExecutionRecord
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.planner.ActionPlanner
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.PhraseWakeWordDetector
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import kotlinx.coroutines.runBlocking

/**
 * Standalone deterministic CLI demo for D_N_TASKS (Locked) showcasing:
 * 1. End-to-end voiceprint unlock + Play Store Notion install + Notes launch
 * 2. Safety confirmation gate before outbound WhatsApp messaging while driving
 * 3. Anti-spoofing replay defense blocking an unauthorized voice sample
 */
fun main() = runBlocking {
    println("====================================================")
    println("  D_N_TASKS (Locked) - iQOO Builders Cup Prototype  ")
    println("  Team: Monish's Team (CO390U)                      ")
    println("====================================================\n")

    val ownerEmbedding = floatArrayOf(0.85f, 0.25f, 0.40f, 0.15f)
    val verifier = AcousticVoiceprintVerifier().apply {
        enroll(
            VoiceprintProfile(
                ownerId = "monish",
                displayName = "Monish",
                referenceEmbedding = ownerEmbedding
            )
        )
    }

    val wakeDetector = PhraseWakeWordDetector()
    val contextMonitor = AdaptiveContextMonitor()
    val planner = ActionPlanner()

    // Scenario 1: Locked device -> Voice unlock -> Play Store -> Install Notion -> Open Notes
    println("--- SCENARIO 1: Voice Unlock & Cross-App Play Store Install ---")
    val sim1 = SimulatedDeviceExecutor(initialLocked = true, requireScrollBeforeInstallVisible = true)
    val loop1 = AgentExecutionLoop(
        deviceExecutor = sim1,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, sim1),
        stepDelayMs = 0L
    )

    val lockedContext = contextMonitor.evaluate(
        SensorTelemetry(
            linearAccelerationMs2 = 0.15f,
            gyroRotationRadSec = 0.02f,
            proximityNearCm = 12.0f,
            isScreenOn = true,
            isDeviceLocked = true
        )
    )
    val rawTranscript = "Hey Locked, unlock my phone, search for Notion on the Play Store, install it, and open my notes"
    val wakeEvent = wakeDetector.evaluateTranscript(rawTranscript, confidence = 0.94, context = lockedContext)
    val command = wakeDetector.stripWakePhrase(rawTranscript)
    println("Wake detected: ${wakeEvent?.wakePhrase} (confidence=${wakeEvent?.confidence})")
    println("Stripped command: \"$command\"")

    val plan1 = planner.plan(command)
    val ownerSample = VoiceSample(
        embedding = floatArrayOf(0.84f, 0.26f, 0.39f, 0.15f),
        durationMs = 1100L,
        signalToNoiseDb = 24.0f,
        livenessScore = 0.93f
    )
    val result1 = loop1.execute(
        plan = plan1,
        voiceSample = ownerSample,
        contextProvider = { lockedContext },
        observer = consoleObserver()
    )
    println("Result 1: success=${result1.success}, completed=${result1.completedSteps}/${result1.totalSteps}")
    println("Summary: ${result1.summary}\n")

    // Scenario 2: Driving context + High-risk confirmation gate for sending a message
    println("--- SCENARIO 2: Hands-Free Driving Context + Safety Confirmation Gate ---")
    val sim2 = SimulatedDeviceExecutor(initialLocked = false)
    val loop2 = AgentExecutionLoop(
        deviceExecutor = sim2,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, sim2),
        stepDelayMs = 0L
    )
    val drivingContext = contextMonitor.evaluate(
        SensorTelemetry(
            linearAccelerationMs2 = 0.95f,
            gyroRotationRadSec = 0.10f,
            proximityNearCm = 15.0f,
            isScreenOn = true,
            isDeviceLocked = false,
            isInVehicleSpeedHint = true
        )
    )
    println("Context: ${drivingContext.summary}")
    val plan2 = planner.plan("Open WhatsApp and send a message to Priya saying I am running 10 minutes late")
    val result2 = loop2.execute(
        plan = plan2,
        voiceSample = ownerSample,
        contextProvider = { drivingContext },
        confirmationHandler = ConfirmationHandler { step, decision, ctx ->
            println("  [VOICE GATE (${ctx.feedbackMode})] ${decision.promptMessage}")
            println("  [USER VOICE REPLY] \"Confirm\"")
            ConfirmationResponse.APPROVED
        },
        observer = consoleObserver()
    )
    println("Result 2: success=${result2.success}, sentMessage='${sim2.getLastSentMessage()}'\n")

    // Scenario 3: Anti-spoofing replay defense
    println("--- SCENARIO 3: Anti-Spoofing Replay Attack Defense ---")
    val sim3 = SimulatedDeviceExecutor(initialLocked = true)
    val loop3 = AgentExecutionLoop(
        deviceExecutor = sim3,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, sim3),
        stepDelayMs = 0L
    )
    val replaySample = VoiceSample(
        embedding = ownerEmbedding,
        durationMs = 900L,
        signalToNoiseDb = 22.0f,
        livenessScore = 0.35f,
        isReplaySuspected = true
    )
    val plan3 = planner.plan("Unlock my phone and open Play Store")
    val result3 = loop3.execute(
        plan = plan3,
        voiceSample = replaySample,
        contextProvider = { lockedContext },
        observer = consoleObserver()
    )
    println("Result 3: success=${result3.success}, abortedReason=${result3.abortedReason}")
}

private fun consoleObserver() = object : ExecutionObserver {
    override fun onStepStarted(step: ActionStep, index: Int, total: Int) {
        println("  [$index/$total] START ${step.type}: ${step.description}")
    }

    override fun onStepCompleted(record: StepExecutionRecord) {
        println("        -> ${record.status} (${record.attempts} attempt(s)): ${record.message}")
    }
}
