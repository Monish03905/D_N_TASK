package com.dntasks.agent

import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.GroundingCandidate
import com.dntasks.agent.model.MatchSource
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.perception.HybridLocalScreenGrounder
import com.dntasks.agent.perception.NodeMatcher
import com.dntasks.agent.perception.OnDeviceVlmDelegate
import com.dntasks.agent.perception.UiTreeParser
import com.dntasks.agent.simulation.SimulatedUiScenarios
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NodeMatcherAndGroundingTest {

    private val matcher = NodeMatcher()
    private val parser = UiTreeParser()

    @Test
    fun `promotes click target to clickable parent when label is inside child textview`() {
        val tree = SimulatedUiScenarios.playStoreSearchResults("Notion", installed = false)
        val match = matcher.findBestMatch(tree, "Install", ActionType.CLICK_ELEMENT)

        assertNotNull(match)
        assertEquals("vending_action_button_wrapper", match!!.node.nodeId)
        assertTrue(match.node.isClickable)
        assertEquals(MatchSource.EXACT_TEXT, match.source)
    }

    @Test
    fun `matches editable input field by hint text`() {
        val tree = SimulatedUiScenarios.playStoreSearchInput()
        val match = matcher.findBestMatch(tree, "Search", ActionType.INPUT_TEXT)

        assertNotNull(match)
        assertEquals("vending_search_edit", match!!.node.nodeId)
        assertTrue(match.node.isEditable)
    }

    @Test
    fun `uses spatial heuristic grounding for unlabeled top-bar search icon`() = runTest {
        val unlabeledTree = SimulatedUiScenarios.unlabeledIconScreen()
        val grounder = HybridLocalScreenGrounder()

        val candidates = grounder.groundElement("search", unlabeledTree)
        assertTrue(candidates.isNotEmpty())
        val matched = grounder.matchGroundedNode(candidates.first(), unlabeledTree)
        assertEquals("unlabeled_top_search", matched.node.nodeId)
        assertEquals(MatchSource.VISION_GROUNDING, matched.source)
    }

    @Test
    fun `prefers local vlm delegate when screenshot buffer is supplied`() = runTest {
        val unlabeledTree = SimulatedUiScenarios.unlabeledIconScreen()
        val delegate = OnDeviceVlmDelegate { query, _, _, _ ->
            listOf(
                GroundingCandidate(
                    label = query,
                    bounds = UiBounds(870, 2030, 1000, 2160),
                    confidence = 0.96,
                    visualHint = "On-device VLM FAB"
                )
            )
        }
        val grounder = HybridLocalScreenGrounder(vlmDelegate = delegate)
        val candidates = grounder.groundElement(
            query = "compose note",
            uiTree = unlabeledTree,
            screenshotRgba = byteArrayOf(1, 2, 3, 4)
        )

        assertEquals(0.96, candidates.first().confidence)
        val matched = grounder.matchGroundedNode(candidates.first(), unlabeledTree)
        assertEquals("unlabeled_fab_compose", matched.node.nodeId)
    }

    @Test
    fun `ui tree parser summarizes visible actionable hierarchy`() {
        val summary = parser.formatCompactHierarchy(SimulatedUiScenarios.playStoreHome())
        assertTrue(summary.contains("com.android.vending"))
        assertTrue(summary.contains("vending_search_bar_btn"))
    }
}
