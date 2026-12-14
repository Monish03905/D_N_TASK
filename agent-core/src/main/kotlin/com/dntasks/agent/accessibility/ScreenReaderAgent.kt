package com.dntasks.agent.accessibility

import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

data class ScreenSummary(
    val packageName: String,
    val windowTitle: String,
    val visibleTextItems: List<String>,
    val clickableActions: List<String>,
    val editableFields: List<String>,
    val spokenScript: String
)

/**
 * Summarizes an active Android [UiTree] into a concise, privacy-safe spoken script
 * for visually impaired users and eyes-free driving.
 */
class ScreenReaderAgent {

    fun summarize(tree: UiTree, maxItems: Int = 8): ScreenSummary {
        val nodes = tree.flatten().filter { it.isVisibleToUser && it.isEnabled }
        val textItems = linkedSetOf<String>()
        val actions = linkedSetOf<String>()
        val inputs = linkedSetOf<String>()

        for (node in nodes) {
            val label = sanitize(node)
            if (label.isBlank()) continue
            when {
                node.isEditable -> inputs += label
                node.isClickable -> actions += label
                else -> textItems += label
            }
        }

        val limitedTexts = textItems.take(maxItems)
        val limitedActions = actions.take(maxItems)
        val limitedInputs = inputs.take(4)
        val title = tree.windowTitle?.takeIf { it.isNotBlank() } ?: tree.packageName

        val spoken = buildString {
            append("You are on ").append(title).append(". ")
            if (limitedTexts.isNotEmpty()) {
                append("Screen reads: ").append(limitedTexts.joinToString(", ")).append(". ")
            }
            if (limitedInputs.isNotEmpty()) {
                append("Input fields: ").append(limitedInputs.joinToString(", ")).append(". ")
            }
            if (limitedActions.isNotEmpty()) {
                append("Available actions: ").append(limitedActions.joinToString(", ")).append(".")
            }
            if (limitedTexts.isEmpty() && limitedInputs.isEmpty() && limitedActions.isEmpty()) {
                append("No readable text elements were detected on this screen.")
            }
        }.trim()

        return ScreenSummary(
            packageName = tree.packageName,
            windowTitle = title,
            visibleTextItems = limitedTexts,
            clickableActions = limitedActions,
            editableFields = limitedInputs,
            spokenScript = spoken
        )
    }

    private fun sanitize(node: UiNode): String {
        val sensitive = node.className.contains("Password", ignoreCase = true) ||
            node.viewIdResourceName.orEmpty().contains("password", ignoreCase = true) ||
            node.viewIdResourceName.orEmpty().contains("pin", ignoreCase = true)
        return if (sensitive) "[Redacted sensitive field]" else node.primaryLabel.trim()
    }
}
