package com.dntasks.agent.simulation

import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.emergency.EmergencyDispatcher
import com.dntasks.agent.emergency.EmergencyHandler
import com.dntasks.agent.emergency.EmergencyLocation
import com.dntasks.agent.executor.AgentExecutionLoop
import com.dntasks.agent.executor.ConfirmationHandler
import com.dntasks.agent.executor.DeviceActionExecutor
import com.dntasks.agent.executor.ExecutionObserver
import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.SensorTelemetry
import com.dntasks.agent.model.StepExecutionRecord
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiTree
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.notifications.IncomingNotification
import com.dntasks.agent.notifications.NotificationRelay
import com.dntasks.agent.notifications.NotificationReplyBridge
import com.dntasks.agent.perception.GridNumberingEngine
import com.dntasks.agent.planner.ActionPlanner
import com.dntasks.agent.planner.SafetyGate
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.PhraseWakeWordDetector
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import kotlinx.coroutines.runBlocking

/**
 * Standalone deterministic CLI demo for D_N_TASKS (Locked) showcasing:
 * 1. End-to-end voiceprint unlock + Play Store Notion install + Notes launch
 * 2. Driving context + SafetyGate confirmation before WhatsApp message
 * 3. Anti-spoofing replay defense
 * 4. "Morning Briefing" routine (unlock + NotificationRelay briefing + Notion + ScreenReaderAgent)
 * 5. Numbered Grid Overlay fallback ("Tap 2" on unlabeled screen) + Offline Emergency SOS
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
    val safetyGate = SafetyGate()
    val planner = ActionPlanner()
    val ownerSample = VoiceSample(
        embedding = floatArrayOf(0.84f, 0.26f, 0.39f, 0.15f),
        durationMs = 1100L,
        signalToNoiseDb = 24.0f,
        livenessScore = 0.93f
    )

    // Scenario 1: Locked device -> Voice unlock -> Play Store -> Install Notion -> Open Notes
    println("--- SCENARIO 1: Voice Unlock & Cross-App Play Store Install ---")
    val sim1 = SimulatedDeviceExecutor(initialLocked = true, requireScrollBeforeInstallVisible = true)
    val loop1 = AgentExecutionLoop(
        deviceExecutor = sim1,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, sim1),
        safetyGuardrails = safetyGate,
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
    val result1 = loop1.execute(
        plan = planner.plan(command),
        voiceSample = ownerSample,
        contextProvider = { lockedContext },
        observer = consoleObserver()
    )
    println("Result 1: success=${result1.success}, completed=${result1.completedSteps}/${result1.totalSteps}\n")

    // Scenario 2: Driving context + High-risk confirmation gate for sending a message
    println("--- SCENARIO 2: Hands-Free Driving Context + SafetyGate Confirmation ---")
    val sim2 = SimulatedDeviceExecutor(initialLocked = false)
    val loop2 = AgentExecutionLoop(
        deviceExecutor = sim2,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, sim2),
        safetyGuardrails = safetyGate,
        stepDelayMs = 0L
    )
    val drivingContext = contextMonitor.evaluate(
        SensorTelemetry(
            linearAccelerationMs2 = 0.95f,
            gyroRotationRadSec = 0.10f,
            proximityNearCm = 15.0f,
            isScreenOn = true,
            isDeviceLocked = false,
            isInVehicleSpeedHint = true,
            batteryPercent = 18,
            isPowerSaveMode = true
        )
    )
    println("Context: ${drivingContext.summary} (dutyCycle=${drivingContext.dutyCycleIntervalMs}ms)")
    val result2 = loop2.execute(
        plan = planner.plan("Open WhatsApp and send a message to Priya saying I am running 10 minutes late"),
        voiceSample = ownerSample,
        contextProvider = { drivingContext },
        confirmationHandler = ConfirmationHandler { _, decision, ctx ->
            println("  [TTS GATE (${ctx.feedbackMode})] ${decision.promptMessage}")
            println("  [STT REPLY] \"Confirm\"")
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
        safetyGuardrails = safetyGate,
        stepDelayMs = 0L
    )
    val replaySample = VoiceSample(
        embedding = ownerEmbedding,
        durationMs = 900L,
        signalToNoiseDb = 22.0f,
        livenessScore = 0.35f,
        isReplaySuspected = true
    )
    val result3 = loop3.execute(
        plan = planner.plan("Unlock my phone and open Play Store"),
        voiceSample = replaySample,
        contextProvider = { lockedContext },
        observer = consoleObserver()
    )
    println("Result 3: success=${result3.success}, abortedReason=${result3.abortedReason}\n")

    // Scenario 4: Routine "Morning Briefing" + NotificationRelay + ScreenReaderAgent
    println("--- SCENARIO 4: Routine 'Morning Briefing' (Notifications + Notion + Screen Reader) ---")
    val sim4 = SimulatedDeviceExecutor(initialLocked = true)
    val relay4 = NotificationRelay(
        replyBridge = object : NotificationReplyBridge {
            override suspend fun sendReply(notificationId: String, replyText: String): Boolean = true
        }
    ).apply {
        push(
            IncomingNotification(
                id = "n1",
                appName = "WhatsApp",
                packageName = "com.whatsapp",
                sender = "Priya",
                message = "Review slides before 5 PM!"
            )
        )
    }
    val loop4 = AgentExecutionLoop(
        deviceExecutor = sim4,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, sim4),
        safetyGuardrails = safetyGate,
        notificationRelay = relay4,
        stepDelayMs = 0L
    )
    val result4 = loop4.execute(
        plan = planner.plan("Morning Briefing"),
        voiceSample = ownerSample,
        contextProvider = { lockedContext },
        observer = consoleObserver()
    )
    println("Result 4: success=${result4.success}, spokenOutput='${result4.spokenOutput}'\n")

    // Scenario 5: Numbered Grid Overlay Fallback ("Tap 2") + Offline Emergency SOS
    println("--- SCENARIO 5: Grid Overlay ('Tap 2') & Offline Emergency SOS ---")
    val unlabeledScreen = SimulatedUiScenarios.unlabeledIconScreen()
    val badges = GridNumberingEngine().buildGrid(unlabeledScreen)
    println("Grid badges generated: " + badges.joinToString { "#${it.index} ${it.label}" })
    val unlabeledExec = object : DeviceActionExecutor by SimulatedDeviceExecutor(initialLocked = false) {
        override suspend fun currentUiTree(): UiTree = unlabeledScreen
        override suspend fun clickCoordinates(bounds: UiBounds): Boolean = true
    }
    val sosDispatcher = object : EmergencyDispatcher {
        override suspend fun placeSpeakerphoneCall(phoneNumber: String, enableSpeakerphone: Boolean): Boolean = true
        override suspend fun sendLocationSms(recipientPhone: String, body: String): Boolean = true
        override suspend fun lastKnownLocation(): EmergencyLocation = EmergencyLocation(17.385, 78.4867, "GPS")
    }
    val loop5 = AgentExecutionLoop(
        deviceExecutor = unlabeledExec,
        voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier, SimulatedDeviceExecutor(initialLocked = false)),
        emergencyHandler = EmergencyHandler(dispatcher = sosDispatcher),
        stepDelayMs = 0L
    )
    val resGrid = loop5.execute(planner.plan("Tap 2"), ownerSample, { drivingContext }, observer = consoleObserver())
    val resSos = loop5.execute(planner.plan("Emergency SOS"), ownerSample, { drivingContext }, observer = consoleObserver())
    println("Result 5 (Grid & SOS): grid=${resGrid.success}, sos=${resSos.success} ('${resSos.spokenOutput}')")
}

private fun consoleObserver() = object : ExecutionObserver {
    override fun onStepStarted(step: ActionStep, index: Int, total: Int) {
        println("  [$index/$total] START ${step.type}: ${step.description}")
    }

    override fun onStepCompleted(record: StepExecutionRecord) {
        println("        -> ${record.status} (${record.attempts} attempt(s)): ${record.message}")
    }

    override fun onSpokenOutput(spokenText: String, context: ContextSnapshot) {
        println("        [TTS (${context.feedbackMode})] \"$spokenText\"")
    }
}
