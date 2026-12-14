package com.dntasks.agent

import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.executor.AgentExecutionLoop
import com.dntasks.agent.executor.ConfirmationHandler
import com.dntasks.agent.executor.DeviceActionExecutor
import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.ConfirmationResponse
import com.dntasks.agent.model.ExecutionPlan
import com.dntasks.agent.model.SensorTelemetry
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree
import com.dntasks.agent.model.VoiceSample
import com.dntasks.agent.model.VoiceprintProfile
import com.dntasks.agent.planner.ActionPlanner
import com.dntasks.agent.simulation.SimulatedDeviceExecutor
import com.dntasks.agent.simulation.SimulatedUiScenarios
import com.dntasks.agent.voice.AcousticVoiceprintVerifier
import com.dntasks.agent.voice.VoiceUnlockCoordinator
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AgentExecutionLoopTest {

    private val ownerEmbedding = floatArrayOf(0.8f, 0.4f, 0.2f, 0.1f)
    private val validSample = VoiceSample(
        embedding = floatArrayOf(0.81f, 0.39f, 0.21f, 0.10f),
        durationMs = 1000L,
        signalToNoiseDb = 24.0f,
        livenessScore = 0.92f
    )
    private val monitor = AdaptiveContextMonitor()
    private val planner = ActionPlanner()

    private fun enrolledVerifier(): AcousticVoiceprintVerifier =
        AcousticVoiceprintVerifier().apply {
            enroll(VoiceprintProfile("monish", "Monish", ownerEmbedding))
        }

    @Test
    fun `executes full multi-step unlock play store install and open notes with scroll recovery`() = runTest {
        val sim = SimulatedDeviceExecutor(
            initialLocked = true,
            requireScrollBeforeInstallVisible = true
        )
        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(enrolledVerifier(), sim),
            stepDelayMs = 0L
        )
        val plan = planner.plan("Unlock my phone, search for Notion on the Play Store, install it, and open my notes")
        val context = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = true))

        val result = loop.execute(plan, validSample, { context })

        assertTrue(result.success, result.summary)
        assertEquals(plan.steps.size, result.completedSteps)
        assertFalse(sim.isLocked)
        assertTrue(sim.isTargetAppInstalled())
        assertTrue(sim.actionLog.contains("SCROLL_FORWARD"))
    }

    @Test
    fun `blocks outbound message when user denies confirmation gate`() = runTest {
        val sim = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(enrolledVerifier(), sim),
            stepDelayMs = 0L
        )
        val plan = planner.plan("Open WhatsApp and send a message to Priya saying Hello")
        val context = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = false))

        val result = loop.execute(
            plan = plan,
            voiceSample = validSample,
            contextProvider = { context },
            confirmationHandler = ConfirmationHandler { _, _, _ -> ConfirmationResponse.DENIED }
        )

        assertFalse(result.success)
        assertEquals("CONFIRMATION_DENIED", result.abortedReason)
        assertNull(sim.getLastSentMessage())
    }

    @Test
    fun `completes outbound message when user approves confirmation gate`() = runTest {
        val sim = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(enrolledVerifier(), sim),
            stepDelayMs = 0L
        )
        val plan = planner.plan("Open WhatsApp and send a message to Priya saying On my way")
        val context = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = false))

        val result = loop.execute(
            plan = plan,
            voiceSample = validSample,
            contextProvider = { context },
            confirmationHandler = ConfirmationHandler { _, _, _ -> ConfirmationResponse.APPROVED }
        )

        assertTrue(result.success)
        assertEquals("On my way", sim.getLastSentMessage())
    }

    @Test
    fun `aborts with CONFIRMATION_TIMED_OUT when user confirmation exceeds timeout`() = runTest {
        val sim = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = sim,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(enrolledVerifier(), sim),
            stepDelayMs = 0L,
            confirmationTimeoutMs = 50L
        )
        val plan = planner.plan("Uninstall TikTok")
        val context = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = false))

        val result = loop.execute(
            plan = plan,
            voiceSample = validSample,
            contextProvider = { context },
            confirmationHandler = ConfirmationHandler { _, _, _ ->
                delay(500L)
                ConfirmationResponse.APPROVED
            }
        )

        assertFalse(result.success)
        assertEquals("CONFIRMATION_TIMED_OUT", result.abortedReason)
    }

    @Test
    fun `fails step cleanly when step timeoutMs is exceeded`() = runTest {
        val slowExecutor = object : DeviceActionExecutor by SimulatedDeviceExecutor(initialLocked = false) {
            override suspend fun currentUiTree(): UiTree {
                delay(400L)
                return SimulatedUiScenarios.homeLauncher()
            }
        }
        val simBridge = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = slowExecutor,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(enrolledVerifier(), simBridge),
            stepDelayMs = 0L
        )
        val plan = ExecutionPlan(
            planId = "timeout-test",
            rawUtterance = "Tap Play Store",
            steps = listOf(
                ActionStep(
                    id = "step-1",
                    type = ActionType.CLICK_ELEMENT,
                    description = "Tap Play Store",
                    targetQuery = "Play Store",
                    timeoutMs = 50L
                )
            )
        )
        val context = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = false))

        val result = loop.execute(plan, validSample, { context })

        assertFalse(result.success)
        assertTrue(result.records.single().message.contains("timed out", ignoreCase = true))
    }

    @Test
    fun `executes grounding fallback click on unlabeled icon in execution loop`() = runTest {
        val clickedBounds = mutableListOf<UiBounds>()
        val unlabeledExecutor = object : DeviceActionExecutor by SimulatedDeviceExecutor(initialLocked = false) {
            override suspend fun currentUiTree(): UiTree = SimulatedUiScenarios.unlabeledIconScreen()
            override suspend fun clickCoordinates(bounds: UiBounds): Boolean {
                clickedBounds += bounds
                return true
            }
        }
        val simBridge = SimulatedDeviceExecutor(initialLocked = false)
        val loop = AgentExecutionLoop(
            deviceExecutor = unlabeledExecutor,
            voiceUnlockCoordinator = VoiceUnlockCoordinator(enrolledVerifier(), simBridge),
            stepDelayMs = 0L
        )
        val plan = ExecutionPlan(
            planId = "grounding-test",
            rawUtterance = "Tap compose",
            steps = listOf(
                ActionStep(
                    id = "step-1",
                    type = ActionType.CLICK_ELEMENT,
                    description = "Tap compose",
                    targetQuery = "compose"
                )
            )
        )
        val context = monitor.evaluate(SensorTelemetry(isScreenOn = true, isDeviceLocked = false))

        val result = loop.execute(plan, validSample, { context })

        assertTrue(result.success, result.summary)
        assertTrue(result.records.single().usedVisionGrounding)
        assertEquals(1, clickedBounds.size)
    }
}
