package com.dntasks.agent

import com.dntasks.agent.context.AdaptiveContextMonitor
import com.dntasks.agent.model.FeedbackMode
import com.dntasks.agent.model.MotionState
import com.dntasks.agent.model.SensorTelemetry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ContextMonitorTest {

    private val monitor = AdaptiveContextMonitor()

    @Test
    fun `selects hands-free eyes-free mode when driving`() {
        val snapshot = monitor.evaluate(
            SensorTelemetry(
                linearAccelerationMs2 = 0.9f,
                gyroRotationRadSec = 0.08f,
                proximityNearCm = 10.0f,
                isScreenOn = true,
                isInVehicleSpeedHint = true
            )
        )
        assertEquals(MotionState.DRIVING, snapshot.motionState)
        assertEquals(FeedbackMode.HANDS_FREE_EYES_FREE, snapshot.feedbackMode)
        assertTrue(snapshot.preferAudioConfirmation)
    }

    @Test
    fun `suppresses wake triggers when proximity near and screen off`() {
        val snapshot = monitor.evaluate(
            SensorTelemetry(
                proximityNearCm = 0.5f,
                isScreenOn = false,
                isDeviceLocked = true
            )
        )
        assertTrue(snapshot.isInPocket)
        assertEquals(FeedbackMode.SUPPRESSED_IN_POCKET, snapshot.feedbackMode)
        assertFalse(snapshot.allowWakeUnlock)
    }

    @Test
    fun `detects walking motion with elevated acceleration and gyro rotation`() {
        val snapshot = monitor.evaluate(
            SensorTelemetry(
                linearAccelerationMs2 = 2.4f,
                gyroRotationRadSec = 0.85f,
                proximityNearCm = 12.0f,
                isScreenOn = true
            )
        )
        assertEquals(MotionState.WALKING, snapshot.motionState)
        assertEquals(FeedbackMode.VOICE_CONCISE, snapshot.feedbackMode)
    }
}
