package com.dntasks.agent

import com.dntasks.agent.accessibility.ScreenReaderAgent
import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.emergency.EmergencyDispatcher
import com.dntasks.agent.emergency.EmergencyHandler
import com.dntasks.agent.emergency.EmergencyLocation
import com.dntasks.agent.executor.AgentExecutionLoop
import com.dntasks.agent.executor.ConfirmationHandler
import com.dntasks.agent.executor.DeviceActionExecutor
import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ExecutionPlan
import com.dntasks.agent.model.FailureRecoveryPolicy
import com.dntasks.agent.model.PowerProfile
import com.dntasks.agent.model.SensorTelemetry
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
import com.dntasks.agent.routines.RoutineManager
import com.dntasks.agent.routines.VoiceRoutine
import com.dntasks.agent.simulation.SimulatedDeviceExecutor
import com.dntasks.agent.simulation.SimulatedUiScenarios
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DailyFeaturesAndAccessibilityTest {

    private val ownerEmbedding = floatArrayOf(0.85f, 0.25f, 0.40f, 0.15f)
    private val validSample = VoiceSample(
        embedding = floatArrayOf(0.84f, 0.26f, 0.39f, 0.15f),
        durationMs = 1000L,
        signalToNoiseDb = 24.0f,
        livenessScore = 0.92f
    )
    private val monitor = AdaptiveContextMonitor()
    private val normalContext = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = false))

    private fun verifier(): AcousticVoiceprintVerifier =
        AcousticVoiceprintVerifier().apply {
            enroll(VoiceprintProfile("monish", "Monish", ownerEmbedding))
        }

    @Test
    fun `routine manager expands built-in and custom routines into executable plans`() {
        val manager = RoutineManager()
        val planner = ActionPlanner(routineManager = manager)

        val morningPlan = planner.plan("Morning Briefing")
        assertEquals("routine-morning", morningPlan.extractedParams["routine_id"])
        assertEquals(
            listOf(
                ActionType.UNLOCK_DEVICE,
                ActionType.READ_NOTIFICATIONS,
                ActionType.OPEN_APP,
                ActionType.SUMMARIZE_SCREEN
            ),
            morningPlan.steps.map { it.type }
        )

        manager.registerRoutine(
            VoiceRoutine(
                id = "custom-standup",
                triggerPhrase = "standup prep",
                description = "Open Notion and summarize tasks",
                chainedCommands = listOf("open Notion", "summarize screen")
            )
        )
        val customPlan = planner.plan("run standup prep")
        assertEquals("custom-standup", customPlan.extractedParams["routine_id"])
        assertEquals(listOf(ActionType.OPEN_APP, ActionType.SUMMARIZE_SCREEN), customPlan.steps.map { it.type })
    }

    @Test
    fun `grid numbering engine resolves tap 2 and click 1 deterministically`() = runTest {
        val tree = SimulatedUiScenarios.unlabeledIconScreen()
        val badges = GridNumberingEngine().buildGrid(tree)

        assertEquals(2, badges.size)
        assertEquals("unlabeled_top_search", badges[0].node.nodeId)
        assertEquals("unlabeled_fab_compose", badges[1].node.nodeId)

        val clickedIds = mutableListOf<String>()
        val simBridge = SimulatedDeviceExecutor(initialLocked = false)
        val executor = object : DeviceActionExecutor by simBridge {
            override suspend fun currentUiTree(): UiTree = tree
            override suspend fun clickNode(node: com.dntasks.agent.model.UiNode): Boolean {
                clickedIds += node.nodeId
                return true
            }
        }
        val loop = AgentExecutionLoop(
            deviceExecutor = executor,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier(), simBridge),
            stepDelayMs = 0L
        )
        val plan = ActionPlanner().plan("Tap 2")
        val result = loop.execute(plan, validSample, { normalContext })

        assertTrue(result.success)
        assertEquals(listOf("unlabeled_fab_compose"), clickedIds)
    }

    @Test
    fun `screen reader agent summarizes screen hierarchy concisely`() {
        val summary = ScreenReaderAgent().summarize(SimulatedUiScenarios.notionNotesHome())
        assertEquals("Notion - Notes", summary.windowTitle)
        assertTrue(summary.spokenScript.contains("Notes"))
        assertTrue(summary.spokenScript.contains("New Note"))
    }

    @Test
    fun `notification relay reads unread messages and requires SafetyGate confirmation to reply`() = runTest {
        val sentReplies = mutableListOf<Pair<String, String>>()
        val relay = NotificationRelay(
            replyBridge = object : NotificationReplyBridge {
                override suspend fun sendReply(notificationId: String, replyText: String): Boolean {
                    sentReplies += notificationId to replyText
                    return true
                }
            }
        )
        relay.push(
            IncomingNotification(
                id = "n-1",
                appName = "WhatsApp",
                packageName = "com.whatsapp",
                sender = "Priya",
                message = "Call me after lunch"
            )
        )

        val sim = SimulatedDeviceExecutor(initialLocked = false)
        val safetyGate = SafetyGate()
        assertEquals(true, safetyGate.parseSpokenConfirmation("Confirm"))
        assertEquals(false, safetyGate.parseSpokenConfirmation("Cancel"))
        assertNull(safetyGate.parseSpokenConfirmation("maybe later"))

        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier(), sim),
            safetyGuardrails = safetyGate,
            notificationRelay = relay,
            stepDelayMs = 0L
        )
        val plan = ActionPlanner().plan("Read my notifications, then reply saying On my way")
        val result = loop.execute(
            plan = plan,
            voiceSample = validSample,
            contextProvider = { normalContext },
            confirmationHandler = ConfirmationHandler { _, _, _ -> ConfirmationResponse.APPROVED }
        )

        assertTrue(result.success)
        assertEquals(listOf("n-1" to "On my way"), sentReplies)
    }

    @Test
    fun `emergency handler triggers speakerphone call and location SMS on SOS phrase`() = runTest {
        var placedCall: Pair<String, Boolean>? = null
        var sentSms: Pair<String, String>? = null
        val emergencyHandler = EmergencyHandler(
            dispatcher = object : EmergencyDispatcher {
                override suspend fun placeSpeakerphoneCall(phoneNumber: String, enableSpeakerphone: Boolean): Boolean {
                    placedCall = phoneNumber to enableSpeakerphone
                    return true
                }

                override suspend fun sendLocationSms(recipientPhone: String, body: String): Boolean {
                    sentSms = recipientPhone to body
                    return true
                }

                override suspend fun lastKnownLocation(): EmergencyLocation =
                    EmergencyLocation(17.385, 78.4867, "GPS")
            }
        )

        val sim = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier(), sim),
            emergencyHandler = emergencyHandler,
            stepDelayMs = 0L
        )
        val result = loop.execute(ActionPlanner().plan("Emergency SOS"), validSample, { normalContext })

        assertTrue(result.success)
        assertEquals("112" to true, placedCall)
        assertNotNull(sentSms)
        assertTrue(sentSms!!.second.contains("17.385,78.4867"))
    }

    @Test
    fun `context monitor engages low-power duty cycle when battery is low`() {
        val lowBatt = monitor.evaluate(
            SensorTelemetry(
                batteryPercent = 14,
                isPowerSaveMode = true,
                isCharging = false
            )
        )
        assertEquals(PowerProfile.LOW_POWER_DUTY_CYCLE, lowBatt.powerProfile)
        assertEquals(3_000L, lowBatt.dutyCycleIntervalMs)
    }

    @Test
    fun `execution loop performs rollback navigation when step fails with rollback policy`() = runTest {
        val sim = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(verifier(), sim),
            stepDelayMs = 0L
        )
        val plan = ExecutionPlan(
            planId = "rollback-test",
            rawUtterance = "Tap missing button",
            steps = listOf(
                ActionStep(
                    id = "step-1",
                    type = ActionType.CLICK_ELEMENT,
                    description = "Tap nonexistent element",
                    targetQuery = "NonExistentButton",
                    maxRetries = 0,
                    failureRecoveryPolicy = FailureRecoveryPolicy.NAVIGATE_BACK
                )
            )
        )

        val result = loop.execute(plan, validSample, { normalContext })

        assertFalse(result.success)
        assertTrue(result.rollbackPerformed)
        assertTrue(result.records.single().rolledBack)
        assertTrue(sim.actionLog.contains("NAVIGATE_BACK"))
    }
}
