package com.dntasks.agent.perception

import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

/**
 * Extracts actionable nodes from a live [UiTree] while redacting sensitive credential
 * inputs so screen contents remain local and privacy-safe even in diagnostics.
 */
class UiTreeParser {

    fun extractActionableNodes(tree: UiTree): List<UiNode> {
        return tree.flatten().filter { node ->
            node.isVisibleToUser && node.isEnabled &&
                (node.isActionable || node.primaryLabel.isNotBlank())
        }
    }

    fun formatCompactHierarchy(tree: UiTree, maxNodes: Int = 40): String {
        val nodes = extractActionableNodes(tree).take(maxNodes)
        val header = "Window(pkg=${tree.packageName}, locked=${tree.isDeviceLocked}, title=${tree.windowTitle ?: "none"})"
        val body = nodes.joinToString(separator = "\n") { node ->
            val label = sanitizeLabel(node)
            val flags = buildList {
                if (node.isClickable) add("click")
                if (node.isEditable) add("edit")
                if (node.isScrollable) add("scroll")
            }.joinToString(",")
            "  - [${node.nodeId}] ${node.className.substringAfterLast('.')}($flags) label='$label' id='${node.viewIdResourceName.orEmpty()}' bounds=(${node.bounds.left},${node.bounds.top},${node.bounds.right},${node.bounds.bottom})"
        }
        return if (body.isEmpty()) header else "$header\n$body"
    }

    private fun sanitizeLabel(node: UiNode): String {
        val isSensitiveField = node.className.contains("Password", ignoreCase = true) ||
            node.viewIdResourceName.orEmpty().contains("password", ignoreCase = true) ||
            node.viewIdResourceName.orEmpty().contains("pin", ignoreCase = true)
        return if (isSensitiveField) "[REDACTED]" else node.primaryLabel
    }
}
