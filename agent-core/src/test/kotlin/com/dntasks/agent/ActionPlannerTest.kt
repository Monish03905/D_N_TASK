package com.dntasks.agent

import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.RiskLevel
import com.dntasks.agent.planner.ActionPlanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ActionPlannerTest {

    private val planner = ActionPlanner()

    @Test
    fun `decomposes full locked play store install and notes command`() {
        val utterance = "Unlock my phone, search for Notion on the Play Store, install it, and open my notes"
        val plan = planner.plan(utterance)

        assertEquals(
            listOf(
                ActionType.UNLOCK_DEVICE,
                ActionType.OPEN_APP,
                ActionType.SEARCH_UI,
                ActionType.CLICK_ELEMENT,
                ActionType.VERIFY_STATE,
                ActionType.OPEN_APP,
                ActionType.VERIFY_STATE
            ),
            plan.steps.map { it.type }
        )

        assertEquals("com.android.vending", plan.steps[1].targetPackage)
        assertEquals("Notion", plan.steps[2].inputText)
        assertEquals("Install", plan.steps[3].targetQuery)
        assertEquals("Installed", plan.steps[4].expectedText)
        assertEquals("notion.id", plan.steps[5].targetPackage)
        assertEquals("Notion", plan.extractedParams["search_query"])
        assertEquals("Notion", plan.extractedParams["install_target"])
    }

    @Test
    fun `decomposes whatsapp messaging flow with high-risk send step`() {
        val utterance = "Open WhatsApp and send a message to Priya saying I am running 10 minutes late"
        val plan = planner.plan(utterance)

        assertEquals("com.whatsapp", plan.steps.first().targetPackage)
        val sendStep = plan.steps.last()
        assertEquals(ActionType.CLICK_ELEMENT, sendStep.type)
        assertEquals("Send", sendStep.targetQuery)
        assertEquals(RiskLevel.HIGH, sendStep.riskOverride)
        assertEquals("Priya", plan.extractedParams["recipient"])
        assertEquals("I am running 10 minutes late", plan.extractedParams["message_body"])
    }

    @Test
    fun `handles empty utterance safely`() {
        val plan = planner.plan("   ")
        assertTrue(plan.steps.isEmpty())
    }

    @Test
    fun `decomposes short unlock play store search and install phrasing`() {
        val plan = planner.plan("Unlock phone, open Play Store, search Notion, and install it")

        assertEquals(
            listOf(
                ActionType.UNLOCK_DEVICE,
                ActionType.OPEN_APP,
                ActionType.SEARCH_UI,
                ActionType.CLICK_ELEMENT,
                ActionType.VERIFY_STATE
            ),
            plan.steps.map { it.type }
        )
        assertEquals("com.android.vending", plan.steps[1].targetPackage)
        assertEquals("Notion", plan.steps[2].inputText)
        assertEquals("Notion", plan.extractedParams["install_target"])
    }

    @Test
    fun `flags delete app and email clauses as high risk`() {
        val deletePlan = planner.plan("Delete WhatsApp")
        assertEquals(RiskLevel.HIGH, deletePlan.steps.single().riskOverride)

        val emailPlan = planner.plan("Send email to Priya saying Slide deck is ready")
        assertEquals(RiskLevel.HIGH, emailPlan.steps.last().riskOverride)
        assertEquals("Priya", emailPlan.extractedParams["recipient"])
    }
}
