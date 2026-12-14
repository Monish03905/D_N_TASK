package com.dntasks.agent

import com.dntasks.agent.model.ActionStep
import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.RiskLevel
import com.dntasks.agent.planner.ActionPlanner
import com.dntasks.agent.planner.SafetyGuardrails
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SafetyGuardrailsTest {

    private val guardrails = SafetyGuardrails()
    private val planner = ActionPlanner()

    @Test
    fun `requires confirmation for payments uninstalls and permissions`() {
        val paymentPlan = planner.plan("Pay 500 rupees on Google Pay")
        val uninstallPlan = planner.plan("Uninstall TikTok")
        val permissionPlan = planner.plan("Grant location permission")

        assertTrue(guardrails.evaluate(paymentPlan.steps.single()).requiresConfirmation)
        assertEquals(RiskLevel.HIGH, guardrails.evaluate(paymentPlan.steps.single()).riskLevel)

        assertTrue(guardrails.evaluate(uninstallPlan.steps.single()).requiresConfirmation)
        assertTrue(guardrails.evaluate(permissionPlan.steps.single()).requiresConfirmation)
    }

    @Test
    fun `does not require confirmation for benign search and navigation`() {
        val openStep = ActionStep(
            id = "s1",
            type = ActionType.OPEN_APP,
            description = "Open Play Store",
            targetPackage = "com.android.vending"
        )
        val searchStep = ActionStep(
            id = "s2",
            type = ActionType.SEARCH_UI,
            description = "Search for Notion",
            targetQuery = "Search",
            inputText = "Notion"
        )

        val openDecision = guardrails.evaluate(openStep)
        val searchDecision = guardrails.evaluate(searchStep)

        assertFalse(openDecision.requiresConfirmation)
        assertEquals(RiskLevel.LOW, openDecision.riskLevel)
        assertFalse(searchDecision.requiresConfirmation)
    }
}
