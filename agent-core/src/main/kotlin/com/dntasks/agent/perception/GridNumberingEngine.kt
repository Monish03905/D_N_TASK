package com.dntasks.agent.perception

import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

data class GridBadge(
    val index: Int,
    val node: UiNode,
    val bounds: UiBounds,
    val label: String
)

/**
 * Assigns deterministic 1-based numbered badges to clickable/editable UI nodes in top-to-bottom,
 * left-to-right reading order so motor-impaired users can say "Tap 2" or "Click 4" on unlabeled UIs.
 */
class GridNumberingEngine(
    private val maxBadges: Int = 30
) {

    fun buildGrid(tree: UiTree): List<GridBadge> {
        val actionable = tree.flatten()
            .filter {
                it.isVisibleToUser &&
                    it.isEnabled &&
                    (it.isClickable || it.isEditable) &&
                    it.bounds.isValid
            }
            .sortedWith(compareBy<UiNode> { it.bounds.top / 40 }.thenBy { it.bounds.left })
            .take(maxBadges)

        return actionable.mapIndexed { idx, node ->
            GridBadge(
                index = idx + 1,
                node = node,
                bounds = node.bounds,
                label = node.primaryLabel.ifBlank { node.className.substringAfterLast('.') }
            )
        }
    }

    fun resolveIndex(tree: UiTree, index: Int): GridBadge? {
        if (index <= 0) return null
        return buildGrid(tree).firstOrNull { it.index == index }
    }
}
