package com.dntasks.agent.perception

import com.dntasks.agent.model.GroundingCandidate
import com.dntasks.agent.model.MatchSource
import com.dntasks.agent.model.NodeMatchResult
import com.dntasks.agent.model.UiBounds
import com.dntasks.agent.model.UiNode
import com.dntasks.agent.model.UiTree

/**
 * Privacy-preserving on-device screen grounding contract.
 * Implementations inspect pixels and/or spatial UI geometry locally (never uploaded to cloud)
 * when Accessibility nodes lack clear text or content-description labels.
 */
interface LocalScreenGrounder {
    suspend fun groundElement(
        query: String,
        uiTree: UiTree,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400,
        screenshotRgba: ByteArray? = null
    ): List<GroundingCandidate>
}

/**
 * Optional local Vision-Language Model delegate (e.g., MediaPipe / ExecuTorch / NPU runtime)
 * injected by the Android host module when pixel grounding weights are available.
 */
fun interface OnDeviceVlmDelegate {
    suspend fun inferBoundingBoxes(
        query: String,
        screenshotRgba: ByteArray,
        width: Int,
        height: Int
    ): List<GroundingCandidate>
}

/**
 * Hybrid local grounder: uses [OnDeviceVlmDelegate] when pixel buffer and model are present,
 * and falls back to spatial/structural heuristics over unlabeled clickable nodes.
 */
class HybridLocalScreenGrounder(
    private val vlmDelegate: OnDeviceVlmDelegate? = null
) : LocalScreenGrounder {

    override suspend fun groundElement(
        query: String,
        uiTree: UiTree,
        screenWidth: Int,
        screenHeight: Int,
        screenshotRgba: ByteArray?
    ): List<GroundingCandidate> {
        if (vlmDelegate != null && screenshotRgba != null && screenshotRgba.isNotEmpty()) {
            val vlmResults = vlmDelegate.inferBoundingBoxes(query, screenshotRgba, screenWidth, screenHeight)
            if (vlmResults.isNotEmpty()) {
                return vlmResults.sortedByDescending { it.confidence }
            }
        }
        return inferFromUnlabeledGeometry(query, uiTree, screenWidth, screenHeight)
    }

    fun matchGroundedNode(
        candidate: GroundingCandidate,
        uiTree: UiTree
    ): NodeMatchResult {
        val matchingNode = uiTree.flatten()
            .filter { it.isVisibleToUser && it.isEnabled && it.bounds.isValid }
            .minByOrNull { node ->
                val dx = node.bounds.centerX - candidate.bounds.centerX
                val dy = node.bounds.centerY - candidate.bounds.centerY
                (dx * dx) + (dy * dy)
            }
            ?: UiNode(
                nodeId = "grounded-virtual-node",
                className = "android.view.View",
                packageName = uiTree.packageName,
                contentDescription = candidate.label,
                bounds = candidate.bounds,
                isClickable = true
            )

        return NodeMatchResult(
            node = matchingNode,
            score = candidate.confidence,
            source = MatchSource.VISION_GROUNDING,
            reason = "Local grounding matched '${candidate.label}' (${candidate.visualHint})"
        )
    }

    private fun inferFromUnlabeledGeometry(
        query: String,
        uiTree: UiTree,
        screenWidth: Int,
        screenHeight: Int
    ): List<GroundingCandidate> {
        val q = query.lowercase()
        val unlabeledActionables = uiTree.flatten().filter {
            it.isVisibleToUser && it.isEnabled && it.isClickable && it.primaryLabel.isBlank() && it.bounds.isValid
        }
        if (unlabeledActionables.isEmpty()) return emptyList()

        val candidates = mutableListOf<GroundingCandidate>()
        for (node in unlabeledActionables) {
            val b = node.bounds
            val isTopBar = b.centerY < (screenHeight * 0.22)
            val isBottomRightFab = b.centerX > (screenWidth * 0.65) && b.centerY > (screenHeight * 0.72)
            val isBottomBar = b.centerY > (screenHeight * 0.85)
            val isImageButton = node.className.contains("ImageButton", true) ||
                node.className.contains("ImageView", true) ||
                node.className.contains("FloatingActionButton", true)

            val confidence = when {
                (q.contains("search") || q.contains("find")) && isTopBar && isImageButton -> 0.78
                (q.contains("compose") || q.contains("new") || q.contains("add") || q.contains("send")) && isBottomRightFab -> 0.76
                (q.contains("back") || q.contains("close")) && b.centerX < (screenWidth * 0.25) && isTopBar -> 0.74
                (q.contains("menu") || q.contains("more") || q.contains("settings")) && b.centerX > (screenWidth * 0.75) && isTopBar -> 0.72
                (q.contains("home") || q.contains("profile") || q.contains("tab")) && isBottomBar -> 0.65
                else -> 0.0
            }

            if (confidence > 0.0) {
                candidates += GroundingCandidate(
                    label = query,
                    bounds = UiBounds(b.left, b.top, b.right, b.bottom),
                    confidence = confidence,
                    visualHint = "Spatial heuristic (${node.className.substringAfterLast('.')})"
                )
            }
        }
        return candidates.sortedByDescending { it.confidence }
    }
}
