package com.dntasks.agent.model

enum class ActionType {
    UNLOCK_DEVICE,
    OPEN_APP,
    SEARCH_UI,
    CLICK_ELEMENT,
    CLICK_GRID_INDEX,
    INPUT_TEXT,
    SCROLL_FORWARD,
    SCROLL_BACKWARD,
    NAVIGATE_BACK,
    NAVIGATE_HOME,
    WAIT_FOR_IDLE,
    VERIFY_STATE,
    SUMMARIZE_SCREEN,
    READ_NOTIFICATIONS,
    REPLY_NOTIFICATION,
    TRIGGER_EMERGENCY_SOS
}

enum class RiskLevel {
    LOW,
    MEDIUM,
    HIGH
}

enum class StepStatus {
    PENDING,
    RUNNING,
    AWAITING_CONFIRMATION,
    SUCCEEDED,
    SKIPPED,
    FAILED
}

enum class ConfirmationResponse {
    APPROVED,
    DENIED,
    TIMED_OUT
}

enum class FailureRecoveryPolicy {
    NONE,
    NAVIGATE_BACK,
    NAVIGATE_HOME
}

data class SafetyDecision(
    val riskLevel: RiskLevel,
    val requiresConfirmation: Boolean,
    val reason: String,
    val promptMessage: String? = null
)

data class ActionStep(
    val id: String,
    val type: ActionType,
    val description: String,
    val targetPackage: String? = null,
    val targetQuery: String? = null,
    val targetGridIndex: Int? = null,
    val inputText: String? = null,
    val expectedPackage: String? = null,
    val expectedText: String? = null,
    val maxRetries: Int = 2,
    val timeoutMs: Long = 8_000L,
    val allowScrollRecovery: Boolean = true,
    val failureRecoveryPolicy: FailureRecoveryPolicy = FailureRecoveryPolicy.NONE,
    val riskOverride: RiskLevel? = null,
    val metadata: Map<String, String> = emptyMap()
)

data class ExecutionPlan(
    val planId: String,
    val rawUtterance: String,
    val steps: List<ActionStep>,
    val extractedParams: Map<String, String> = emptyMap(),
    val createdAtMs: Long = System.currentTimeMillis()
)

data class StepExecutionRecord(
    val stepId: String,
    val type: ActionType,
    val description: String,
    val status: StepStatus,
    val attempts: Int,
    val message: String,
    val matchedNodeSummary: String? = null,
    val usedVisionGrounding: Boolean = false,
    val rolledBack: Boolean = false,
    val durationMs: Long = 0L
)

data class ExecutionResult(
    val planId: String,
    val rawUtterance: String,
    val success: Boolean,
    val completedSteps: Int,
    val totalSteps: Int,
    val records: List<StepExecutionRecord>,
    val summary: String,
    val spokenOutput: String? = null,
    val rollbackPerformed: Boolean = false,
    val abortedReason: String? = null
)
