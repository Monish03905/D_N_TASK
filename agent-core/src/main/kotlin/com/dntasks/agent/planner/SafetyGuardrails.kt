package com.dntasks.agent.planner

import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.RiskLevel
import com.dntasks.agent.model.SafetyDecision

/**
 * Enforces human/voice confirmation gates before irreversible or sensitive device actions:
 * financial transactions, app uninstalls/deletions, outgoing messages, and permission changes.
 */
class SafetyGuardrails(
    private val extraHighRiskKeywords: Set<String> = emptySet()
) {

    fun evaluate(step: ActionStep): SafetyDecision {
        step.riskOverride?.let { override ->
            return when (override) {
                RiskLevel.HIGH -> SafetyDecision(
                    riskLevel = RiskLevel.HIGH,
                    requiresConfirmation = true,
                    reason = "Step flagged as high-risk action (${step.description}).",
                    promptMessage = "Please confirm: ${step.description}. Say 'Confirm' or tap Approve to continue."
                )
                RiskLevel.MEDIUM -> SafetyDecision(
                    riskLevel = RiskLevel.MEDIUM,
                    requiresConfirmation = false,
                    reason = "Medium-risk device interaction."
                )
                RiskLevel.LOW -> SafetyDecision(
                    riskLevel = RiskLevel.LOW,
                    requiresConfirmation = false,
                    reason = "Safe navigation or read-only step."
                )
            }
        }

        val combinedText = listOfNotNull(
            step.description,
            step.targetQuery,
            step.inputText,
            step.metadata["category"]
        ).joinToString(" ").lowercase()

        val matchedCategory = detectHighRiskCategory(combinedText, step.type)
        if (matchedCategory != null) {
            return SafetyDecision(
                riskLevel = RiskLevel.HIGH,
                requiresConfirmation = true,
                reason = "High-risk category detected: $matchedCategory",
                promptMessage = "Confirmation required before $matchedCategory: '${step.description}'. Say Confirm to proceed."
            )
        }

        return when (step.type) {
            ActionType.UNLOCK_DEVICE,
            ActionType.INPUT_TEXT -> SafetyDecision(
                riskLevel = RiskLevel.MEDIUM,
                requiresConfirmation = false,
                reason = "Authenticated state or text entry step."
            )
            else -> SafetyDecision(
                riskLevel = RiskLevel.LOW,
                requiresConfirmation = false,
                reason = "Standard UI navigation/verification step."
            )
        }
    }

    private fun detectHighRiskCategory(text: String, type: ActionType): String? {
        if (type != ActionType.CLICK_ELEMENT && type != ActionType.OPEN_APP && type != ActionType.INPUT_TEXT) {
            return null
        }

        val paymentTerms = setOf("pay", "checkout", "confirm payment", "purchase", "transfer money", "upi")
        val destructiveTerms = setOf("uninstall", "delete", "erase", "remove account", "factory reset")
        val outboundTerms = setOf("send message", "send email", "post", "publish", "place order")
        val permissionTerms = setOf("grant permission", "revoke permission", "allow access", "device admin")

        return when {
            paymentTerms.any { text.contains(it) } -> "financial payment"
            destructiveTerms.any { text.contains(it) } -> "app uninstall or data deletion"
            outboundTerms.any { text.contains(it) } -> "sending an external message"
            permissionTerms.any { text.contains(it) } -> "system permission modification"
            extraHighRiskKeywords.any { text.contains(it.lowercase()) } -> "custom restricted action"
            else -> null
        }
    }
}
