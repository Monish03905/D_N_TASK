package com.dntasks.agent.planner

import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.ExecutionPlan
import com.dntasks.agent.model.RiskLevel
import java.util.UUID

/**
 * Converts natural language commands into ordered, verifiable [ActionStep] sequences
 * with state assertions, retry budgets, and explicit risk metadata.
 */
class ActionPlanner(
    private val intentParser: NaturalLanguageIntentParser = NaturalLanguageIntentParser()
) {

    fun plan(utterance: String, planId: String = UUID.randomUUID().toString().take(8)): ExecutionPlan {
        val parsed = intentParser.parse(utterance)
        val steps = mutableListOf<ActionStep>()
        var index = 1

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
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.OPEN_APP,
                        description = "Open ${intent.appName}",
                        targetPackage = intent.packageName,
                        expectedPackage = intent.packageName,
                        maxRetries = 2,
                        allowScrollRecovery = false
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
                        maxRetries = 2
                    )
                }

                is ParsedIntent.ClickElement -> {
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.CLICK_ELEMENT,
                        description = "Tap '${intent.targetLabel}'",
                        targetQuery = intent.targetLabel,
                        riskOverride = if (intent.isHighRiskAction) RiskLevel.HIGH else null,
                        maxRetries = 2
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
                    steps += ActionStep(
                        id = nextId(),
                        type = ActionType.NAVIGATE_HOME,
                        description = "Navigate to Home screen",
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
            rawUtterance = parsed.normalizedUtterance,
            steps = steps,
            extractedParams = parsed.extractedParams
        )
    }
}
