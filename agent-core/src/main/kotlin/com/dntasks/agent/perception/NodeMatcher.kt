package com.dntasks.agent.perception

import com.dntasks.agent.model.ActionType
import com.dntasks.agent.model.MatchSource
import com.dntasks.agent.model.NodeMatchResult
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

/**
 * Ranks [UiNode] candidates in a [UiTree] by semantic label, content description,
 * resource ID, and actionability flags, propagating clicks to clickable ancestors when needed.
 */
class NodeMatcher(
    private val minAcceptanceScore: Double = 0.45
) {

    fun findBestMatch(
        tree: UiTree,
        query: String,
        actionType: ActionType
    ): NodeMatchResult? {
        val normalizedQuery = query.trim().lowercase()
        if (normalizedQuery.isEmpty()) return null

        val parentByChildId = buildParentIndex(tree.root)
        val candidates = mutableListOf<NodeMatchResult>()

        for (node in tree.flatten()) {
            if (!node.isVisibleToUser || !node.isEnabled) continue

            val scored = scoreNode(node, normalizedQuery, actionType) ?: continue
            val targetNode = resolveActionableTarget(node, actionType, parentByChildId)
            candidates += scored.copy(node = targetNode)
        }

        return candidates
            .filter { it.score >= minAcceptanceScore }
            .maxByOrNull { it.score }
    }

    private fun scoreNode(
        node: UiNode,
        query: String,
        actionType: ActionType
    ): NodeMatchResult? {
        val text = node.text?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.trim()?.lowercase().orEmpty()
        val hint = node.hintText?.trim()?.lowercase().orEmpty()
        val resId = node.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()

        val actionBonus = when (actionType) {
            ActionType.INPUT_TEXT, ActionType.SEARCH_UI -> if (node.isEditable) 0.20 else 0.0
            ActionType.CLICK_ELEMENT -> if (node.isClickable) 0.12 else 0.0
            else -> 0.0
        }

        return when {
            text == query -> NodeMatchResult(
                node = node,
                score = (1.0 + actionBonus).coerceAtMost(1.2),
                source = MatchSource.EXACT_TEXT,
                reason = "Exact text match '$text'"
            )

            desc == query -> NodeMatchResult(
                node = node,
                score = (0.95 + actionBonus).coerceAtMost(1.15),
                source = MatchSource.CONTENT_DESCRIPTION,
                reason = "Exact content-description match '$desc'"
            )

            hint.contains(query) && (actionType == ActionType.INPUT_TEXT || actionType == ActionType.SEARCH_UI) -> NodeMatchResult(
                node = node,
                score = 0.88 + actionBonus,
                source = MatchSource.EDITABLE_HINT,
                reason = "Editable hint match '$hint'"
            )

            resId.isNotBlank() && resId.contains(query.replace(" ", "_")) -> NodeMatchResult(
                node = node,
                score = 0.82 + actionBonus,
                source = MatchSource.RESOURCE_ID,
                reason = "Resource ID match '$resId'"
            )

            text.contains(query) || desc.contains(query) -> NodeMatchResult(
                node = node,
                score = 0.72 + actionBonus,
                source = MatchSource.FUZZY_LABEL,
                reason = "Substring label match"
            )

            else -> {
                val overlap = tokenOverlap(query, "$text $desc $hint $resId")
                if (overlap > 0.0) {
                    NodeMatchResult(
                        node = node,
                        score = (overlap * 0.65) + actionBonus,
                        source = MatchSource.FUZZY_LABEL,
                        reason = "Token overlap=${"%.2f".format(overlap)}"
                    )
                } else if ((actionType == ActionType.INPUT_TEXT || actionType == ActionType.SEARCH_UI) && node.isEditable) {
                    NodeMatchResult(
                        node = node,
                        score = 0.50,
                        source = MatchSource.EDITABLE_HINT,
                        reason = "Fallback editable node on active screen"
                    )
                } else {
                    null
                }
            }
        }
    }

    private fun resolveActionableTarget(
        node: UiNode,
        actionType: ActionType,
        parentByChildId: Map<String, UiNode>
    ): UiNode {
        val needsClickableFallback = actionType == ActionType.CLICK_ELEMENT ||
            (actionType == ActionType.SEARCH_UI && !node.isEditable)
        if (needsClickableFallback && !node.isClickable) {
            var current: UiNode? = parentByChildId[node.nodeId]
            while (current != null) {
                if (current.isClickable && current.isEnabled && current.isVisibleToUser) {
                    return current
                }
                current = parentByChildId[current.nodeId]
            }
        }
        return node
    }

    private fun buildParentIndex(root: UiNode): Map<String, UiNode> {
        val map = mutableMapOf<String, UiNode>()
        fun visit(parent: UiNode) {
            for (child in parent.children) {
                map[child.nodeId] = parent
                visit(child)
            }
        }
        visit(root)
        return map
    }

    private fun tokenOverlap(query: String, candidate: String): Double {
        val qTokens = query.split(Regex("\\s+")).filter { it.length > 1 }.toSet()
        if (qTokens.isEmpty()) return 0.0
        val cTokens = candidate.split(Regex("[\\s_:/-]+")).filter { it.length > 1 }.toSet()
        if (cTokens.isEmpty()) return 0.0
        val hits = qTokens.count { it in cTokens }
        return hits.toDouble() / qTokens.size.toDouble()
    }
}
