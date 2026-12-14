package com.dntasks.agent.planner

import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.ExecutionPlan
import com.dntasks.agent.model.FailureRecoveryPolicy
import com.dntasks.agent.model.RiskLevel
import com.dntasks.agent.routines.RoutineManager
import java.util.UUID

/**
 * Converts natural language commands (and single-phrase [RoutineManager] macros) into
 * ordered, verifiable [ActionStep] sequences with state assertions, retry budgets,
 * failure rollback policies, and explicit risk metadata.
 */
class ActionPlanner(
    private val intentParser: NaturalLanguageIntentParser = NaturalLanguageIntentParser(),
    private val routineManager: RoutineManager = RoutineManager()
) {

    fun plan(utterance: String, planId: String = UUID.randomUUID().toString().take(8)): ExecutionPlan {
        val matchedRoutine = routineManager.matchRoutine(utterance)
        val effectiveCommand = matchedRoutine?.let { routineManager.expandToCommandString(it) } ?: utterance
        val parsed = intentParser.parse(effectiveCommand)
        val params = parsed.extractedParams.toMutableMap()
        if (matchedRoutine != null) {
            params["routine_id"] = matchedRoutine.id
            params["routine_trigger"] = matchedRoutine.triggerPhrase
        }

        val steps = mutableListOf<ActionStep>()
        var index = 1
        var insideOpenedApp = false

        fun nextId() = "step-${index++}"

        for (intent in parsed.intents) {
            when (intent) {
                is ParsedIntent.UnlockDevice -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.UNLOCK_DEVICE,
                        description = "Verify owner voiceprint and dismiss lock screen",
                        maxRetries = 1,
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.OpenApp -> {
                    insideOpenedApp = true
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.OPEN_APP,
                        description = "Open ${intent.appName}",
                        targetPackage = intent.packageName,
                        expectedPackage = intent.packageName,
                        maxRetries = 2,
                        allowScrollRecovery = false,
                        failureRecoveryPolicy = FailureRecoveryPolicy.NAVIGATE_HOME
                    )
                }

                is ParsedIntent.SearchUi -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.SEARCH_UI,
                        description = "Search for '${intent.query}'",
                        targetQuery = "Search",
                        inputText = intent.query,
                        expectedText = intent.query,
                        maxRetries = 2,
                        failureRecoveryPolicy = if (insideOpenedApp) FailureRecoveryPolicy.NAVIGATE_BACK else FailureRecoveryPolicy.NONE
                    )
                }

                is ParsedIntent.ClickElement -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = "Tap '${intent.targetLabel}'",
                        targetQuery = intent.targetLabel,
                        riskOverride = if (intent.isHighRiskAction) RiskLevel.HIGH else null,
                        maxRetries = 2,
                        failureRecoveryPolicy = if (insideOpenedApp) FailureRecoveryPolicy.NAVIGATE_BACK else FailureRecoveryPolicy.NONE
                    )
                }

                is ParsedIntent.ClickGridIndex -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_GRID_INDEX,
                        description = "Tap grid badge #${intent.gridIndex}",
                        targetGridIndex = intent.gridIndex,
                        maxRetries = 1,
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.InputText -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.INPUT_TEXT,
                        description = "Enter text '${intent.text}'",
                        targetQuery = intent.fieldHint ?: "Input",
                        inputText = intent.text,
                        maxRetries = 2
                    )
                }

                is ParsedIntent.SendMessage -> {
                    if (!intent.appName.isNullOrBlank() && steps.none { it.type == ActionType.OPEN_APP }) {
                        val pkg = intentParser.resolvePackage(intent.appName)
                        insideOpenedApp = true
                        steps += ActionStep(
                            id = nextId(),
                            type = ActionType.OPEN_APP,
                            description = "Open ${intent.appName}",
                            targetPackage = pkg,
                            expectedPackage = pkg
                        )
                    }
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.SEARCH_UI,
                        description = "Find contact '${intent.recipient}'",
                        targetQuery = "Search",
                        inputText = intent.recipient
                    )
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = "Open chat with ${intent.recipient}",
                        targetQuery = intent.recipient
                    )
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.INPUT_TEXT,
                        description = "Compose message to ${intent.recipient}",
                        targetQuery = "Message",
                        inputText = intent.messageBody
                    )
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = "Send message '${intent.messageBody}' to ${intent.recipient}",
                        targetQuery = "Send",
                        riskOverride = RiskLevel.HIGH,
                        metadata = mapOf("category" to "send message")
                    )
                }

                is ParsedIntent.UninstallApp -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = "Uninstall ${intent.appName}",
                        targetQuery = "Uninstall",
                        riskOverride = RiskLevel.HIGH,
                        metadata = mapOf("category" to "uninstall")
                    )
                }

                is ParsedIntent.PaymentAction -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = intent.summary,
                        targetQuery = "Pay",
                        riskOverride = RiskLevel.HIGH,
                        metadata = mapOf("category" to "financial payment")
                    )
                }

                is ParsedIntent.PermissionChange -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = intent.summary,
                        targetQuery = "Allow",
                        riskOverride = RiskLevel.HIGH,
                        metadata = mapOf("category" to "permission change")
                    )
                }

                is ParsedIntent.ScrollForward -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.SCROLL_FORWARD,
                        description = "Scroll screen forward",
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.ScrollBackward -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.SCROLL_BACKWARD,
                        description = "Scroll screen backward",
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.NavigateBack -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.NAVIGATE_BACK,
                        description = "Navigate back",
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.NavigateHome -> {
                    insideOpenedApp = false
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.NAVIGATE_HOME,
                        description = "Navigate to Home screen",
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.SummarizeScreen -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.SUMMARIZE_SCREEN,
                        description = "Summarize active screen for audio readout",
                        maxRetries = 1,
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.ReadNotifications -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.READ_NOTIFICATIONS,
                        description = "Read unread notifications aloud",
                        maxRetries = 1,
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.ReplyNotification -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.REPLY_NOTIFICATION,
                        description = "Reply to latest notification with '${intent.replyText}'",
                        inputText = intent.replyText,
                        riskOverride = RiskLevel.HIGH,
                        metadata = mapOf("category" to "send message"),
                        maxRetries = 1,
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.TriggerEmergencySos -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.TRIGGER_EMERGENCY_SOS,
                        description = "Trigger offline Emergency SOS speakerphone call and location SMS",
                        maxRetries = 1,
                        allowScrollRecovery = false
                    )
                }

                is ParsedIntent.VerifyTextVisible -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.VERIFY_STATE,
                        description = "Verify '${intent.expectedText}' appears on screen",
                        expectedText = intent.expectedText,
                        maxRetries = 3,
                        allowScrollRecovery = false
                    )
                }
            }
        }

        return ExecutionPlan(
            planId = planId,
            rawUtterance = utterance.trim(),
            steps = steps,
            extractedParams = params
        )
    }
}
