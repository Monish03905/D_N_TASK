package com.dntasks.agent.model

enum class MotionState {
    STATIONARY,
    WALKING,
    DRIVING
}

enum class FeedbackMode {
    VISUAL_AND_CHIME,
    VOICE_CONCISE,
    HANDS_FREE_EYES_FREE,
    SUPPRESSED_IN_POCKET
}

data class SensorTelemetry(
    val linearAccelerationMs2: Float = 0.1f,
    val gyroRotationRadSec: Float = 0.02f,
    val proximityNearCm: Float = 8.0f,
    val isScreenOn: Boolean = true,
    val isDeviceLocked: Boolean = false,
    val isInVehicleSpeedHint: Boolean = false
)

data class ContextSnapshot(
    val motionState: MotionState,
    val isInPocket: Boolean,
    val isScreenOn: Boolean,
    val isDeviceLocked: Boolean,
    val feedbackMode: FeedbackMode,
    val preferAudioConfirmation: Boolean,
    val allowWakeUnlock: Boolean,
    val summary: String
)
