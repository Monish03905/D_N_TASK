package com.dntasks.agent.model

data class UiBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
    val isValid: Boolean get() = width > 0 && height > 0
}

data class UiNode(
    val nodeId: String,
    val className: String,
    val packageName: String,
    val text: String? = null,
    val contentDescription: String? = null,
    val viewIdResourceName: String? = null,
    val bounds: UiBounds = UiBounds(0, 0, 0, 0),
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isScrollable: Boolean = false,
    val isEnabled: Boolean = true,
    val isVisibleToUser: Boolean = true,
    val isFocused: Boolean = false,
    val hintText: String? = null,
    val children: List<UiNode> = emptyList()
) {
    val primaryLabel: String
        get() = listOfNotNull(text, contentDescription, hintText)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

    val isActionable: Boolean
        get() = isVisibleToUser && isEnabled && (isClickable || isEditable || isScrollable)
}

data class UiTree(
    val packageName: String,
    val windowTitle: String? = null,
    val isDeviceLocked: Boolean = false,
    val root: UiNode,
    val capturedAtMs: Long = System.currentTimeMillis()
) {
    fun flatten(): List<UiNode> {
        val out = mutableListOf<UiNode>()
        fun visit(node: UiNode) {
            out += node
            node.children.forEach(::visit)
        }
        visit(root)
        return out
    }
}

enum class MatchSource {
    EXACT_TEXT,
    CONTENT_DESCRIPTION,
    RESOURCE_ID,
    FUZZY_LABEL,
    EDITABLE_HINT,
    VISION_GROUNDING
}

data class NodeMatchResult(
    val node: UiNode,
    val score: Double,
    val source: MatchSource,
    val reason: String
)

data class GroundingCandidate(
    val label: String,
    val bounds: UiBounds,
    val confidence: Double,
    val visualHint: String
)
