package com.dntasks.agent.planner

import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.RiskLevel
import com.dntasks.agent.model.SafetyDecision

/**
 * Enforces explicit human/voice confirmation gates ("Confirm" / "Cancel") before
 * irreversible or sensitive device actions: financial transactions, app uninstalls,
 * outgoing messages/replies, and system/security permission changes.
 */
open class SafetyGuardrails(
    private val extraHighRiskKeywords: Set<String> = emptySet()
) {

    open fun evaluate(step: ActionStep): SafetyDecision {
        step.riskOverride?.let { override ->
            return when (override) {
                RiskLevel.HIGH -> SafetyDecision(
                    riskLevel = RiskLevel.HIGH,
                    requiresConfirmation = true,
                    reason = "Step flagged as high-risk action (${step.description}).",
                    promptMessage = "Please confirm: ${step.description}. Say 'Confirm' or 'Cancel'."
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

        if (step.type == ActionType.REPLY_NOTIFICATION) {
            return SafetyDecision(
                riskLevel = RiskLevel.HIGH,
                requiresConfirmation = true,
                reason = "High-risk category detected: sending an external reply",
                promptMessage = "Please confirm: ${step.description}. Say 'Confirm' or 'Cancel'."
            )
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
                promptMessage = "Confirmation required before $matchedCategory: '${step.description}'. Say 'Confirm' or 'Cancel'."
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
        val permissionTerms = setOf("grant permission", "revoke permission", "allow access", "device admin", "security settings")

        return when {
            paymentTerms.any { text.contains(it) } -> "financial payment"
            destructiveTerms.any { text.contains(it) } -> "app uninstall or data deletion"
            outboundTerms.any { text.contains(it) } -> "sending an external message"
            permissionTerms.any { text.contains(it) } -> "system or security permission modification"
            extraHighRiskKeywords.any { text.contains(it.lowercase()) } -> "custom restricted action"
            else -> null
        }
    }
}

/**
 * SafetyGate alias with explicit spoken-transcript parsing ("Confirm" / "Cancel")
 * for voice-first confirmation flows.
 */
class SafetyGate(
    extraHighRiskKeywords: Set<String> = emptySet()
) : SafetyGuardrails(extraHighRiskKeywords) {

    fun parseSpokenConfirmation(transcript: String): Boolean? {
        val normalized = transcript.trim().lowercase()
        return when {
            normalized.contains("confirm") || normalized.contains("approve") || normalized == "yes" -> true
            normalized.contains("cancel") || normalized.contains("deny") || normalized.contains("stop") || normalized == "no" -> false
            else -> null
        }
    }
}
