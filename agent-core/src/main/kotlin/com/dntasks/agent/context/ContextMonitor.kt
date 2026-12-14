package com.dntasks.agent.context

import com.dntasks.agent.model.ContextSnapshot
import com.dntasks.agent.model.FeedbackMode
import com.dntasks.agent.model.MotionState
import com.dntasks.agent.model.SensorTelemetry

interface ContextMonitor {
    fun evaluate(telemetry: SensorTelemetry): ContextSnapshot
}

/**
 * Classifies phone motion and pocket state from hardware sensors (accelerometer, gyroscope,
 * proximity, and screen state) to adapt voice/visual feedback safely.
 */
class AdaptiveContextMonitor(
    private val pocketProximityThresholdCm: Float = 2.0f,
    private val walkingAccelerationThreshold: Float = 1.6f,
    private val drivingVibrationThreshold: Float = 0.7f
) : ContextMonitor {

    override fun evaluate(telemetry: SensorTelemetry): ContextSnapshot {
        val isInPocket = telemetry.proximityNearCm < pocketProximityThresholdCm && !telemetry.isScreenOn

        val motionState = when {
            telemetry.isInVehicleSpeedHint -> MotionState.DRIVING
            telemetry.linearAccelerationMs2 >= walkingAccelerationThreshold &&
                telemetry.gyroRotationRadSec >= 0.35f -> MotionState.WALKING
            telemetry.linearAccelerationMs2 >= drivingVibrationThreshold &&
                telemetry.gyroRotationRadSec < 0.25f -> MotionState.DRIVING
            else -> MotionState.STATIONARY
        }

        val feedbackMode = when {
            isInPocket -> FeedbackMode.SUPPRESSED_IN_POCKET
            motionState == MotionState.DRIVING -> FeedbackMode.HANDS_FREE_EYES_FREE
            motionState == MotionState.WALKING -> FeedbackMode.VOICE_CONCISE
            else -> FeedbackMode.VISUAL_AND_CHIME
        }

        val preferAudio = feedbackMode == FeedbackMode.HANDS_FREE_EYES_FREE ||
            feedbackMode == FeedbackMode.VOICE_CONCISE

        return ContextSnapshot(
            motionState = motionState,
            isInPocket = isInPocket,
            isScreenOn = telemetry.isScreenOn,
            isDeviceLocked = telemetry.isDeviceLocked,
            feedbackMode = feedbackMode,
            preferAudioConfirmation = preferAudio,
            allowWakeUnlock = !isInPocket,
            summary = "motion=$motionState, pocket=$isInPocket, feedback=$feedbackMode"
        )
    }
}
